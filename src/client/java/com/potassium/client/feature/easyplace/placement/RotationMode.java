package com.potassium.client.feature.easyplace.placement;

/** Cách Easy Place đưa hướng nhìn lên server. */
public enum RotationMode {
    /**
     * Camera đứng yên. Hướng nhìn đi cùng gói di chuyển bình thường của tick, rồi lệnh đặt được gửi ngay sau gói đó
     * trong cùng tick (kiểu callback của Rotations trong Meteor và của easyredstone).
     */
    SYNC("Sync (cùng tick)"),
    /** Xoay camera thật như Anubis gốc: hướng nhìn đi cùng gói di chuyển bình thường, camera của bạn xoay theo. */
    CAMERA("Camera"),
    /** Camera đứng yên, hướng nhìn đi cùng gói di chuyển bình thường qua ServerRotation (như CrystalMacro). */
    SILENT("Silent"),
    /** Cách cũ: tự gửi thêm gói hướng giả trước mỗi lệnh đặt rồi gửi gói trả hướng thật. */
    MANUAL("Manual (cũ)");

    private final String title;

    RotationMode(String title) {
        this.title = title;
    }

    @Override
    public String toString() {
        return this.title;
    }
}
