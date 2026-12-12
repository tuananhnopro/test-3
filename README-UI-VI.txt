POTASSIUM CLIENT - Minecraft 1.21.11 (Fabric, mapping Mojang)
Package gốc: com.potassium.client

CẤU TRÚC THƯ MỤC (src/client/java/com/potassium/client/)
  ClientEntry, PotassiumClient   Điểm vào của mod, khởi tạo module + menu
  config/                        ConfigManager: lưu setting vào config/potassium.json
  input/                         Tên phím
  gui/                           Menu kính (GlassScreen, GlassRenderer, màu, danh mục)
  setting/                       Các loại setting: Bool, Number, Enum, Color, Keybind, Button
  module/                        Module, ModuleManager + các module (CHỈ là lớp vỏ: setting + bật/tắt)
    combat/                        AnchorMacro, AutoTotem, CrystalMacro
    misc/                          AutoSpruceFarm, EasyPlace, TridentUtil, Demo
    settings/                      Interface
  feature/                       Logic thật đứng sau các module
    combat/                        Helper cho macro chiến đấu (xoay, damage, guard...)
    farm/                          SpruceFarmLogic, ZoneRenderer
    easyplace/                     Easy Place (tách từ Anubis)
      placement/                     Đặt block, nước/dung nham (WaterPlacer), chỉnh repeater/comparator (RedstoneTuner),
                                     gỡ lỗi đặt block (PlacementAudit, bật bằng setting "Debug placement")
                                     hướng nhìn: RotationGate (setting "Rotation mode": Sync = đặt ngay sau gói di chuyển cùng tick, Silent = tick sau, Camera = như Anubis gốc, Manual = cũ)
      schematic/                     Đọc schematic Litematica
      inventory/                     Chọn/đổi item
      hopper/                        Xử lý hướng hopper
      util/                          Luật trạng thái block, tia nhìn
  mixin/                         Mọi mixin, gom thành 1 file cấu hình resources/potassium.mixins.json
    easyplace/                     Accessor, Invoker, xoay giả
    trident/                       MixinTridentItem

QUY ƯỚC
- Mỗi tính năng: module/<danh mục>/XxxModule.java (setting) + feature/<tên>/ (logic).
- Mixin mới: tạo trong mixin/<tên>/ rồi thêm "<tên>.TênMixin" vào resources/potassium.mixins.json.
- Module mới: tạo class extends Module, rồi register(new XxxModule()) trong ModuleManager.registerDefaults().

THÊM MODULE (ví dụ)
    public class DemoModule extends Module {
        public final NumberSetting delay = add(new NumberSetting("Delay", "Delay (tick)", 2, 0, 20, 1));
        public DemoModule() {
            super("Demo", "Mô tả ngắn", ModuleCategory.MISC);
            setExclusiveGroup("player-actions");   // tắt các module điều khiển người chơi khác
        }
        @Override protected void onEnable()  { }
        @Override protected void onDisable() { }
        @Override protected void onTick(Minecraft mc) { }
    }

MENU
- Phím mở menu mặc định: Right Shift (đổi trong Settings > Interface).
- Mỗi module có phím tắt riêng: bấm hàng "Keybind" rồi bấm phím; Backspace/Delete = xoá; chuột/Esc = huỷ.
- Setting: Bool (công tắc), Number (thanh trượt), Enum (chuột trái = tiếp, chuột phải = lùi), Color, Keybind.
- Config lưu tự động vào config/potassium.json (setting + phím tắt, KHÔNG lưu trạng thái bật/tắt module).
- Cần Fabric API; Easy Place cần thêm Litematica + malilib.

BUILD
- Build bằng GitHub Actions (.github/workflows/build.yml) hoặc ./gradlew build trên máy.
