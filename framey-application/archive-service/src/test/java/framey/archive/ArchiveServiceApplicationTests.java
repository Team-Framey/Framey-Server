package framey.archive;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
public class ArchiveServiceApplicationTests {
    @DisplayName("애플리케이션 컨텍스트가 정상적으로 로딩된다")
    @Test
    void contextLoads() {
    }
}
