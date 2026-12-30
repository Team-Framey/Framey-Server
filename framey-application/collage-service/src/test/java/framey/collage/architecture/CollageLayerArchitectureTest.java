package framey.collage.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "framey.collage", importOptions = ImportOption.DoNotIncludeTests.class)
class CollageLayerArchitectureTest {

    @ArchTest
    static final ArchRule DOMAIN_DOES_NOT_DEPEND_ON_UPPER_LAYERS = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat()
            .resideInAnyPackage(
                    "..application..",
                    "..infrastructure..",
                    "..presentation..",
                    "framey.web.advice..",
                    "framey.web.swagger..",
                    "org.springframework..",
                    "framey.messaging..",
                    "framey.redis..",
                    "framey.security..",
                    "java.net.http.."
            )
            .because("Domain은 바깥 계층과 HTTP 상태를 모르고 오류의 종류만 ErrorCode로 정한다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule VALUE_OBJECTS_DO_NOT_REFERENCE_ENTITIES = noClasses()
            .that().resideInAPackage("..domain.model..vo..")
            .should().dependOnClassesThat().areAnnotatedWith("jakarta.persistence.Entity")
            .because("값 객체는 영속 엔티티에 의존하지 않는다")
            .allowEmptyShould(true);
}
