package app.bottlenote.alcohols.domain;

import app.bottlenote.alcohols.domain.AlcoholLabelCatalogSource.Data;
import app.bottlenote.common.annotation.DomainRepository;
import java.util.Optional;

@DomainRepository
public interface AlcoholLabelCatalogStore {
  record Version(String digest, int count, long verifiedAt) {}

  Optional<Version> version();

  Data read(Version expected);

  boolean acquire(String token);

  Optional<Version> publish(String token, long verifiedAt, Data data);

  void invalidate();
}
