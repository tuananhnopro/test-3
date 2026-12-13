package com.potassium.client.feature.easyplace.placement;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Chế độ gỡ lỗi: sau mỗi lần đặt block, đối chiếu với schematic rồi ghi vào latest.log (và chat nếu có vấn đề).
 * Ưu tiên trạng thái server báo về (gói cập nhật block), vì client có thể đang hiển thị block "ảo".
 *  - OK         : server xác nhận đúng trạng thái schematic
 *  - WRONG_STATE: đúng loại block nhưng sai thuộc tính (ví dụ facing)
 *  - WRONG_BLOCK: ra block khác
 *  - GHOST      : server báo ô đó trống / không có block
 *  - NO_REPLY   : server không trả lời gì (không ack, không cập nhật) -> lệnh đặt nhiều khả năng bị bỏ qua
 *  - UNVERIFIED : có ack nhưng không có gói cập nhật, chỉ đối chiếu được với những gì client thấy
 */
@Environment(EnvType.CLIENT)
public final class PlacementAudit {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> NOISE = Set.of(
        "north", "east", "south", "west", "up", "down", "shape", "waterlogged", "powered", "lit",
        "triggered", "power", "distance", "persistent", "age", "stage", "occupied", "open");
    private static final long MIN_WAIT_TICKS = 8L;
    private static final long MAX_WAIT_TICKS = 60L;

    private static PlacementAudit instance;

    private static final class Entry {
        final BlockPos pos;
        final BlockState expected;
        final long placedTick;
        final long dueTick;
        final boolean override;
        final boolean sneak;
        final Direction face;
        final float yaw;
        final float pitch;
        BlockState serverState;
        boolean ack;
        long ackTick = -1L;
        long updateTick = -1L;
        String geometry = "";

        Entry(BlockPos pos, BlockState expected, long placedTick, long dueTick, boolean override, boolean sneak, Direction face, float yaw, float pitch) {
            this.pos = pos;
            this.expected = expected;
            this.placedTick = placedTick;
            this.dueTick = dueTick;
            this.override = override;
            this.sneak = sneak;
            this.face = face;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }

    private final Minecraft mc;
    private final Map<Long, Entry> pending = new LinkedHashMap<>();
    private boolean logging;
    private int streak;
    private final List<BlockPos> failed = new ArrayList<>();
    private int good;
    private int bad;
    private long nowTick;

    public PlacementAudit(Minecraft mc) {
        this.mc = mc;
        instance = this;
    }

    /** Chỉ bật/tắt việc ghi log và chat; việc theo dõi (để biết server từ chối) luôn chạy. */
    public void setLogging(boolean logging) {
        this.logging = logging;
    }

    /** Số lệnh đặt đang chờ server xác nhận (chưa có ack, chưa có cập nhật block). */
    public int inFlight() {
        int count = 0;
        for (Entry entry : this.pending.values()) {
            if (!entry.ack && entry.serverState == null) {
                count++;
            }
        }

        return count;
    }

    /** Số lần đặt hỏng liên tiếp gần nhất (về 0 khi có một lần đúng). */
    public int streak() {
        return this.streak;
    }

    /** Các ô vừa bị server từ chối kể từ lần gọi trước. */
    public List<BlockPos> drainFailures() {
        if (this.failed.isEmpty()) {
            return List.of();
        }

        List<BlockPos> copy = new ArrayList<>(this.failed);
        this.failed.clear();
        return copy;
    }

    public void clear() {
        this.pending.clear();
    }

    public void record(BlockState expected, PlacementTarget found, boolean tempSneak, long tick) {
        this.record(expected, found, tempSneak, tick, null);
    }

    public void record(BlockState expected, PlacementTarget found, boolean tempSneak, long tick, BlockHitResult hit) {
        if (this.mc.player == null) {
            return;
        }

        long wait = Math.min(MAX_WAIT_TICKS, MIN_WAIT_TICKS + 2L * this.pingTicks());
        Entry entry = new Entry(found.targetPos(), expected, tick, tick + wait, found.lookOverride(), tempSneak, found.clickedFace(), found.yaw(), found.pitch());
        if (this.logging) {
            entry.geometry = this.describeGeometry(found, hit);
        }

        this.pending.put(found.targetPos().asLong(), entry);
    }

    /** Hình học lúc click: khoảng cách mắt tới điểm click, độ lệch điểm click so với tâm khối, tốc độ di chuyển, ping. */
    private String describeGeometry(PlacementTarget found, BlockHitResult hit) {
        LocalPlayer player = this.mc.player;
        Vec3 eye = player.getEyePosition();
        Vec3 click = hit != null ? hit.getLocation() : found.hitCursor() == null ? null : Vec3.atLowerCornerOf(found.neighborPos()).add(found.hitCursor());
        if (click == null) {
            return "";
        }

        BlockPos neighbor = found.neighborPos();
        Vec3 center = Vec3.atCenterOf(neighbor);
        double offset = Math.max(Math.abs(click.x - center.x), Math.max(Math.abs(click.y - center.y), Math.abs(click.z - center.z)));
        double blockDist = Math.sqrt(new net.minecraft.world.phys.AABB(neighbor).distanceToSqr(eye));
        double targetDist = Math.sqrt(new net.minecraft.world.phys.AABB(found.targetPos()).distanceToSqr(eye));
        double moved = Math.sqrt(player.distanceToSqr(player.xo, player.yo, player.zo));
        return String.format(
            " | eye=(%.2f,%.2f,%.2f) click=(%.2f,%.2f,%.2f) dEyeClick=%.2f dEyeNeighbor=%.2f dEyeTarget=%.2f clickOffset=%.4f(max 0.5000001) moved=%.3f onGround=%b sneakNow=%b ping=%d",
            eye.x, eye.y, eye.z, click.x, click.y, click.z, eye.distanceTo(click), blockDist, targetDist, offset, moved,
            player.onGround(), player.isShiftKeyDown(), this.pingTicks() * 50L);
    }

    public void tick(long tick) {
        this.nowTick = tick;
        if (this.pending.isEmpty() || this.mc.level == null) {
            return;
        }

        Iterator<Entry> iterator = this.pending.values().iterator();
        while (iterator.hasNext()) {
            Entry entry = iterator.next();
            if (tick >= entry.dueTick) {
                iterator.remove();
                this.report(entry, tick);
            }
        }
    }

    /** Mixin gọi khi server gửi cập nhật 1 block (chạy trên luồng game). */
    public static void onBlockUpdate(BlockPos pos, BlockState state) {
        PlacementAudit audit = instance;
        if (audit != null && audit.mc.isSameThread()) {
            Entry entry = audit.pending.get(pos.asLong());
            if (entry != null) {
                entry.serverState = state;
                if (entry.updateTick < 0L) {
                    entry.updateTick = audit.nowTick;
                }
            }
        }
    }

    /** Mixin gọi khi server xác nhận 1 lệnh tương tác (chạy trên luồng game). */
    public static void onAck() {
        PlacementAudit audit = instance;
        if (audit != null && audit.mc.isSameThread()) {
            for (Entry entry : audit.pending.values()) {
                if (!entry.ack) {
                    entry.ackTick = audit.nowTick;
                }

                entry.ack = true;
            }
        }
    }

    private void report(Entry entry, long tick) {
        BlockState clientNow = this.mc.level.getBlockState(entry.pos);
        boolean fromServer = entry.serverState != null;
        BlockState seen = fromServer ? entry.serverState : clientNow;
        String source = fromServer ? "server" : entry.ack ? "client(no update, ack)" : "client(NO REPLY)";

        String verdict;
        String detail = "";
        if (seen.getBlock() != entry.expected.getBlock()) {
            if (seen.isAir() || seen.canBeReplaced()) {
                verdict = "GHOST";
            } else {
                verdict = "WRONG_BLOCK";
                detail = " got=" + blockName(seen);
            }
        } else {
            String diff = this.diff(entry.expected, seen);
            if (!diff.isEmpty()) {
                verdict = "WRONG_STATE";
                detail = " " + diff;
            } else if (fromServer) {
                verdict = "OK";
            } else if (entry.ack) {
                verdict = "UNVERIFIED";
            } else {
                verdict = "NO_REPLY";
                detail = " (client thấy block nhưng server không trả lời gì)";
            }
        }

        boolean fine = verdict.equals("OK") || verdict.equals("UNVERIFIED");
        if (fine) {
            this.good++;
            this.streak = 0;
        } else {
            this.bad++;
            this.streak++;
            this.failed.add(entry.pos);
        }

        if (!this.logging) {
            return;
        }

        String line = String.format(
            "[EasyPlace-audit] %s %s @%d,%d,%d clickFace=%s override=%b sneak=%b rot=(%.1f,%.1f) src=%s wait=%d ackAfter=%s updateAfter=%s%s | ok=%d bad=%d%s",
            verdict, blockName(entry.expected), entry.pos.getX(), entry.pos.getY(), entry.pos.getZ(), entry.face, entry.override,
            entry.sneak, entry.yaw, entry.pitch, source, tick - entry.placedTick,
            entry.ackTick < 0L ? "none" : String.valueOf(entry.ackTick - entry.placedTick),
            entry.updateTick < 0L ? "none" : String.valueOf(entry.updateTick - entry.placedTick),
            detail, this.good, this.bad, entry.geometry);
        LOGGER.info(line);
        if (!fine && this.mc.player != null) {
            this.mc.player.displayClientMessage(Component.literal("§c[EasyPlace] " + verdict + " " + blockName(entry.expected) + detail), false);
        }
    }

    private String diff(BlockState expected, BlockState actual) {
        List<String> parts = new ArrayList<>();
        for (Property<?> property : expected.getProperties()) {
            if (NOISE.contains(property.getName()) || !actual.hasProperty(property)) {
                continue;
            }

            String want = valueName(expected, property);
            String got = valueName(actual, property);
            if (!want.equals(got)) {
                parts.add(property.getName() + ": got " + got + ", expected " + want);
            }
        }

        return String.join("; ", parts);
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static String blockName(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    private long pingTicks() {
        PlayerInfo info = this.mc.player.connection.getPlayerInfo(this.mc.player.getUUID());
        return info == null ? 0L : Math.min(20L, info.getLatency() / 50L);
    }
}
