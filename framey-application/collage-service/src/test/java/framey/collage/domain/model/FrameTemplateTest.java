package framey.collage.domain.model;

import framey.collage.domain.model.constant.SlotShapeType;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FrameTemplateTest {

    @Test
    @DisplayName("프레임은 전달한 값을 그대로 담는다")
    void createsTemplateFromValues() {
        final FrameTemplate template = FrameTemplate.of(
                2L,
                1L,
                6,
                "background",
                "sticker",
                false
        );

        assertThat(template.getFrameId()).isEqualTo(2L);
        assertThat(template.getThemeId()).isEqualTo(1L);
        assertThat(template.getPhotoCount()).isEqualTo(6);
        assertThat(template.getBackgroundKey()).isEqualTo("background");
        assertThat(template.getStickerKey()).isEqualTo("sticker");
        assertThat(template.isActive()).isFalse();
    }

    @Test
    @DisplayName("슬롯은 위치와 모양, 마스크 키를 담는다")
    void createsSlot() {
        final PhotoSlot slot = PhotoSlot.restore(
                5L,
                1L,
                2,
                1,
                2,
                3,
                4,
                -60,
                SlotShapeType.MASK,
                "masks/heart.png",
                3
        );

        assertThat(slot.getFrameSlotId()).isEqualTo(5L);
        assertThat(slot.getFrameId()).isEqualTo(1L);
        assertThat(slot.getSlotNo()).isEqualTo(2);
        assertThat(slot.getX()).isEqualTo(1);
        assertThat(slot.getY()).isEqualTo(2);
        assertThat(slot.getWidth()).isEqualTo(3);
        assertThat(slot.getHeight()).isEqualTo(4);
        assertThat(slot.getRotationDeg()).isEqualTo(-60);
        assertThat(slot.getShapeType()).isEqualTo(SlotShapeType.MASK);
        assertThat(slot.getMaskKey()).isEqualTo("masks/heart.png");
        assertThat(slot.getZIndex()).isEqualTo(3);
    }

    @Test
    @DisplayName("새 슬롯은 ID 없이 전달한 값으로 만든다")
    void createsNewSlotWithoutId() {
        final PhotoSlot slot = PhotoSlot.of(
                1L,
                2,
                1,
                2,
                3,
                4,
                -60,
                SlotShapeType.RECTANGLE,
                null,
                3
        );

        assertThat(slot.getFrameSlotId()).isNull();
        assertThat(slot.getFrameId()).isEqualTo(1L);
        assertThat(slot.getSlotNo()).isEqualTo(2);
        assertThat(slot.getRotationDeg()).isEqualTo(-60);
        assertThat(slot.getMaskKey()).isNull();
        assertThat(slot.getZIndex()).isEqualTo(3);
    }
}
