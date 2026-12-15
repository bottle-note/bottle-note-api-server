package app.bottlenote.vision.fixture;

import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/** 인메모리 테스트의 콜백만 실행한다. 시작 실패와 커밋 결과 불명을 주입할 수 있고 실제 잠금과 커밋은 통합 테스트에서 검증한다. */
public class FakeVisionTransactionManager extends AbstractPlatformTransactionManager {
  private boolean failBegin;
  private boolean failCommit;

  @Override
  protected Object doGetTransaction() {
    return new Object();
  }

  @Override
  protected void doBegin(Object transaction, TransactionDefinition definition) {
    if (failBegin) {
      throw new CannotCreateTransactionException("트랜잭션 시작 실패를 주입했습니다");
    }
  }

  @Override
  protected void doCommit(DefaultTransactionStatus status) {
    if (failCommit) {
      throw new TransactionSystemException("커밋 결과를 알 수 없는 실패를 주입했습니다");
    }
  }

  @Override
  protected void doRollback(DefaultTransactionStatus status) {}

  public void failBegin() {
    this.failBegin = true;
  }

  public void failCommit() {
    this.failCommit = true;
  }
}
