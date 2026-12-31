package framey.collage.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ThemeTest {

    @Test
    @DisplayName("테마는 전달한 값을 그대로 담는다")
    void createsThemeFromValues() {
        final Theme theme = Theme.of(
                1L,
                "KIT",
                "키치",
                2,
                false
        );

        assertThat(theme.getThemeId()).isEqualTo(1L);
        assertThat(theme.getCode()).isEqualTo("KIT");
        assertThat(theme.getDisplayName()).isEqualTo("키치");
        assertThat(theme.getDisplayOrder()).isEqualTo(2);
        assertThat(theme.isActive()).isFalse();
    }
}
