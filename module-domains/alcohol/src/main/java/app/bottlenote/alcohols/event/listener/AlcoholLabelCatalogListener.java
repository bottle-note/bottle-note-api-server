package app.bottlenote.alcohols.event.listener;

import app.bottlenote.alcohols.event.payload.AlcoholLabelCatalogChangedEvent;
import app.bottlenote.alcohols.service.AlcoholLabelCatalogSync;
import app.bottlenote.common.annotation.DomainEventListener;
import app.bottlenote.common.annotation.DomainEventListener.ProcessingType;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@DomainEventListener(type = ProcessingType.SYNCHRONOUS)
@ConditionalOnProperty(name = "alcohol.label-catalog.enabled", havingValue = "true")
@RequiredArgsConstructor
public class AlcoholLabelCatalogListener {
  private final AlcoholLabelCatalogSync sync;

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onCatalogChanged(AlcoholLabelCatalogChangedEvent event) {
    sync.invalidate();
  }
}
