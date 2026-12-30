package framey.web.swagger.customizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

import framey.web.swagger.annotation.PublicApi;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.security.SecurityRequirement;

class PublicApiCustomizerTest {

    private final PublicApiCustomizer customizer = new PublicApiCustomizer();

    @Test
    @DisplayName("공개 API가 아니면 보안 요구를 유지한다")
    void preservesSecurity() throws Exception {
        assertThat(customize(new Controller(), "secured").getSecurity()).hasSize(1);
    }

    @Test
    @DisplayName("메서드, 컨트롤러, 문서 인터페이스 메서드의 공개 API 선언은 보안 요구를 제거한다")
    void clearsPublicSecurity() throws Exception {
        assertThat(customize(new Controller(), "open").getSecurity()).isEmpty();
        assertThat(customize(new PublicController(), "open").getSecurity()).isEmpty();
        assertThat(customize(new DocumentedController(), "open").getSecurity()).isEmpty();
    }

    private Operation customize(final Object controller, final String method) throws NoSuchMethodException {
        final Operation operation = new Operation()
                .security(List.of(new SecurityRequirement().addList("bearer")));
        return customizer.customize(operation, new HandlerMethod(controller, controller.getClass().getMethod(method)));
    }

    static class Controller {
        public void secured() {
        }

        @PublicApi
        public void open() {
        }
    }

    @PublicApi
    static class PublicController {
        public void open() {
        }
    }

    interface ApiDocs {
        @PublicApi
        void open();
    }

    static class DocumentedController implements ApiDocs {
        @Override
        public void open() {
        }
    }
}
