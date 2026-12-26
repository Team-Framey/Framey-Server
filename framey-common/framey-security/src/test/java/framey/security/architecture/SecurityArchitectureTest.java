package framey.security.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "framey.security", importOptions = ImportOption.DoNotIncludeTests.class)
class SecurityArchitectureTest {

    @ArchTest
    static final ArchRule SECURITY_DOES_NOT_DEPEND_ON_SERVICES = noClasses()
            .that().resideInAPackage("framey.security..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("framey.member..", "framey.collage..", "framey.archive..")
            .because("공통 인증 모듈은 특정 서비스의 정책을 알지 않는다")
            .allowEmptyShould(true);
}
