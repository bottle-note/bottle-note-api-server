package app.bottlenote.vision.fixture;

import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/** 인메모리 테스트의 콜백만 실행한다. 시작 실패와 커밋 결과 불명을 주입할 수 있고 실제 잠금과 커밋은 통합 테스트에서 검증한다. */
public class FakeVisionTransactionManager extends AbstractPlatformTransactionManager {
  private boolean failBegin;
  private RuntimeException commitFailure;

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
    if (commitFailure != null) {
      throw commitFailure;
    }
  }

  @Override
  protected void doRollback(DefaultTransactionStatus status) {}

  public void failBegin() {
    this.failBegin = true;
  }

  public void failCommit() {
    failCommitWith(new TransactionSystemException("커밋 결과를 알 수 없는 실패를 주입했습니다"));
  }

  /** 커밋 단계에서 지정한 예외를 던진다. JPA 커밋 예외가 DataAccessException으로 바뀌는 경우를 흉내 낼 때 쓴다. */
  public void failCommitWith(RuntimeException failure) {
    this.commitFailure = failure;
  }
}
