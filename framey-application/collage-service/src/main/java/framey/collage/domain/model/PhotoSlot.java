package framey.collage.domain.model;

import framey.collage.domain.model.constant.SlotShapeType;
import framey.jpa.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(
        name = "frame_slots",
        uniqueConstraints =
            @UniqueConstraint(
                    name = "uk_frame_slot_number",
                    columnNames = {"frame_id", "slot_no"}
            )
)
public class PhotoSlot extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long frameSlotId;

    @Column(updatable = false)
    private Long frameId;

    @Column(updatable = false)
    private int slotNo;

    private double x;

    private double y;

    private double width;

    private double height;

    private double rotationDeg;

    @Enumerated(EnumType.STRING)
    private SlotShapeType shapeType;

    private String maskKey;

    private int zIndex;

    public static PhotoSlot of(
            final Long frameId,
            final int slotNo,
            final double x,
            final double y,
            final double width,
            final double height,
            final double rotationDeg,
            final SlotShapeType shapeType,
            final String maskKey,
            final int zIndex
    ) {
        return new PhotoSlot(
                null,
                frameId,
                slotNo,
                x,
                y,
                width,
                height,
                rotationDeg,
                shapeType,
                maskKey,
                zIndex
        );
    }

    public static PhotoSlot restore(
            final Long frameSlotId,
            final Long frameId,
            final int slotNo,
            final double x,
            final double y,
            final double width,
            final double height,
            final double rotationDeg,
            final SlotShapeType shapeType,
            final String maskKey,
            final int zIndex
    ) {
        return new PhotoSlot(
                frameSlotId,
                frameId,
                slotNo,
                x,
                y,
                width,
                height,
                rotationDeg,
                shapeType,
                maskKey,
                zIndex
        );
    }
}
