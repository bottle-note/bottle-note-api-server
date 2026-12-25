package app.bottlenote.alcohols.service;

import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource;
import app.bottlenote.alcohols.domain.AlcoholLabelCatalogStore.Version;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelCandidateItem;
import app.bottlenote.alcohols.facade.payload.AlcoholLabelSearchInfo;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
class AlcoholLabelCatalog {
  static final long MAX_AGE = Duration.ofMinutes(15).toMillis();
  private final LabelDatabaseFallback fallback;
  private final Clock clock;
  private final Counter hits;
  private final AtomicReference<Snapshot> snapshot =
      new AtomicReference<>(new Snapshot(null, null));

  record Snapshot(Version version, AlcoholLabelIndex index) {}

  @Autowired
  AlcoholLabelCatalog(AlcoholLabelCatalogSource source, ObjectProvider<MeterRegistry> metrics) {
    this(source, Clock.systemUTC(), metrics.getIfAvailable(SimpleMeterRegistry::new));
  }

  AlcoholLabelCatalog(AlcoholLabelCatalogSource source) {
    this(source, Clock.systemUTC());
  }

  AlcoholLabelCatalog(AlcoholLabelCatalogSource source, Clock clock) {
    this(source, clock, new SimpleMeterRegistry());
  }

  private AlcoholLabelCatalog(
      AlcoholLabelCatalogSource source, Clock clock, MeterRegistry registry) {
    this.clock = clock;
    hits = registry.counter("alcohol.label.lookup", "path", "index");
    registry.gauge("alcohol.label.catalog.age.seconds", this, current -> current.ageSeconds());
    fallback = new LabelDatabaseFallback(source, clock, Duration.ofMillis(200), registry);
  }

  private double ageSeconds() {
    Version version = snapshot.get().version();
    return version == null
        ? Double.NaN
        : Math.max(0, clock.millis() - version.verifiedAt()) / 1000.0;
  }

  List<AlcoholLabelCandidateItem> find(AlcoholLabelSearchInfo query) {
    Snapshot current = snapshot.get();
    if (current.index() != null) {
      long age = clock.millis() - current.version().verifiedAt();
      if (usable(age)) {
        hits.increment();
        return current.index().find(query);
      }
    }
    return fallback.find(query);
  }

  static boolean usable(long age) {
    return age >= -1000 && age < MAX_AGE;
  }

  Snapshot current() {
    return snapshot.get();
  }

  void install(Snapshot expected, Version next, AlcoholLabelIndex index) {
    snapshot.compareAndSet(expected, new Snapshot(next, index));
  }

  void invalidate() {
    snapshot.set(new Snapshot(null, null));
  }
}
