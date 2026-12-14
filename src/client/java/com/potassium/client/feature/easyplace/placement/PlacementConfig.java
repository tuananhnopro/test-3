package com.potassium.client.feature.easyplace.placement;

import com.potassium.client.feature.easyplace.inventory.InventoryPickSourceMode;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public record PlacementConfig(
    boolean hopperForceFacing,
    boolean fovFilter,
    double fovDegrees,
    InventoryPickSourceMode inventoryPickSource,
    int tickDelay,
    int placesPerTick,
    boolean placeWater,
    boolean placeLava,
    boolean waterlogBlocks,
    boolean smartFacing,
    boolean tuneRepeaters,
    boolean tuneComparators,
    boolean debugPlacement,
    RotationMode rotationMode,
    int maxInFlight,
    double maxReach,
    boolean aimAfterPlace,
    boolean onlyWhenStill,
    boolean pipeline,
    boolean freezeMovement,
    boolean freezePlaceTickOnly
) {
}
