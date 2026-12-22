package app.rule.api;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import app.rule.AbstractRules;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

/**
 * vision 명령 서비스의 호출 전제를 검사한다. 분석은 모델 응답을 기다리는 동안 DB 연결을 잡지 않아야 하고, 등록 요청은 READ_COMMITTED에 기대므로 상위
 * 트랜잭션 안에서 부르면 교착과 옛 스냅샷 문제가 생긴다. 호출하는 쪽은 클래스와 메서드 어디에도 {@code @Transactional}을 둘 수 없다.
 */
@Tag("rule")
@DisplayName("vision 명령 호출 트랜잭션 규칙")
@SuppressWarnings({"NonAsciiCharacters", "JUnitTestClassNamingConvention"})
public class VisionCommandRules extends AbstractRules {

  private static final Set<String> COMMAND_SERVICES =
      Set.of(
          "app.bottlenote.vision.service.UserVisionService",
          "app.bottlenote.vision.service.VisionAnalysisService",
          "app.bottlenote.vision.service.VisionAnalysisRecordService",
          "app.bottlenote.vision.service.VisionRegistrationService");

  @Test
  public void vision_명령_서비스를_부르는_클래스에는_트랜잭션이_없다() {
    DescribedPredicate<JavaClass> callsCommandService =
        DescribedPredicate.describe(
            "vision 명령 서비스를 호출한다",
            javaClass ->
                !COMMAND_SERVICES.contains(javaClass.getName())
                    && javaClass.getDirectDependenciesFromSelf().stream()
                        .anyMatch(
                            dependency ->
                                COMMAND_SERVICES.contains(dependency.getTargetClass().getName())));

    classes()
        .that(callsCommandService)
        .should(haveNoTransactionalDeclaration())
        .because("명령은 호출자 트랜잭션 없이 호출해야 합니다(분석은 모델 대기, 등록 요청은 READ_COMMITTED 전제)")
        .allowEmptyShould(false)
        .check(importedClasses);
  }

  private static ArchCondition<JavaClass> haveNoTransactionalDeclaration() {
    return new ArchCondition<>("클래스와 메서드에 @Transactional을 두지 않는다") {
      @Override
      public void check(JavaClass javaClass, ConditionEvents events) {
        boolean onClass = javaClass.isMetaAnnotatedWith(Transactional.class);
        boolean onMethod =
            javaClass.getMethods().stream()
                .anyMatch(method -> method.isMetaAnnotatedWith(Transactional.class));
        String message =
            javaClass.getName()
                + (onClass || onMethod ? "에 @Transactional이 있습니다" : "에 @Transactional이 없습니다");
        events.add(
            onClass || onMethod
                ? SimpleConditionEvent.violated(javaClass, message)
                : SimpleConditionEvent.satisfied(javaClass, message));
      }
    };
  }
}
