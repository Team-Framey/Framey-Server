package framey.web.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "framey.web", importOptions = ImportOption.DoNotIncludeTests.class)
class ExceptionArchitectureTest {

    @ArchTest
    static final ArchRule EXCEPTIONS_DO_NOT_DEPEND_ON_FRAMEWORKS = noClasses()
            .that().resideInAPackage("framey.web..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework..", "jakarta..", "io.swagger..")
            .because("Domain이 의존하는 예외 모듈은 웹 기술을 모른다");
}
