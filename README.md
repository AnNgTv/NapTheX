# NapTheX - Plugin Nạp Thẻ Cho Minecraft Server

NapTheX là một plugin Minecraft mạnh mẽ hỗ trợ tích hợp hệ thống nạp thẻ từ các trang web gạch thẻ. Plugin hỗ trợ nhiều loại thẻ cào, ngân hàng (VietQR) và hệ thống phần thưởng linh hoạt.

## ✨ Tính năng chính

- 💳 **Hỗ trợ đa dạng thẻ:** Viettel, Vinaphone, Mobifone, Zing, Garena, v.v.
- 🏦 **Nạp Ngân Hàng/QR:** Tự động tạo mã QR VietQR giúp người chơi thanh toán nhanh chóng.
- 📊 **Cơ sở dữ liệu:** Hỗ trợ MySQL (HikariCP) và Flatfile (YAML).
- 🏆 **Hệ thống mốc nạp:** Tự động trao thưởng khi người chơi đạt các mốc tích lũy.
- 📬 **Phần thưởng Offline:** Đảm bảo người chơi nhận được quà ngay cả khi không online lúc thẻ được duyệt.
- 🔗 **Tích hợp PlaceholderAPI:** Cung cấp đầy đủ placeholder cho top nạp thẻ và tổng nạp.
- 🛠 **Giao diện đa dạng:** Hỗ trợ cả nạp qua Chat và Anvil GUI (Giao diện cái đe).

## 🚀 Cài đặt

1. Tải plugin về và bỏ vào thư mục `plugins` của server.
2. Khởi động lại server để tạo file cấu hình.
3. Mở `config.yml` và nhập `API Key` & `API Secret` từ trang gạch thẻ.
4. Cấu hình các lệnh phần thưởng trong `config.yml` và mốc nạp trong `milestone.yml`.
5. Sử dụng `/ntx reload` để cập nhật cấu hình.

## 🔗 Đồng bộ NIGHTMARE Website & Discord

NapTheX có thể gửi lịch sử giao dịch đã được nhà cung cấp xác nhận và plugin đã xử lý thành công sang backend NIGHTMARE. Plugin không gửi PIN hoặc serial thẻ.

1. Trong môi trường backend, đặt `PLUGIN_SHARED_KEY` thành một chuỗi bí mật đủ dài.
2. Trong `plugins/NapTheX/config.yml`, cấu hình:
   ```yaml
   backend-sync:
     enable: true
     url: "https://YOUR-API-DOMAIN"
     shared-key: "CUNG_GIA_TRI_VOI_PLUGIN_SHARED_KEY"
   ```
3. Khởi động lại server Minecraft.

Dữ liệu được gửi qua HTTPS tới `/internal/plugin/napthex/recharges`. Backend ghi giao dịch theo mã idempotency, sau đó dùng chung dữ liệu cho hồ sơ người chơi, lịch sử nạp, bảng xếp hạng, trang quản trị và thông báo Discord. Nếu backend tạm thời không khả dụng, giao dịch sẽ được giữ trong hàng đợi đồng bộ bền vững của plugin và tự thử lại khi backend hoạt động trở lại.

## 💻 Lệnh & Quyền hạn

| Lệnh | Mô tả | Quyền |
| :--- | :--- | :--- |
| `/napthe` | Mở menu nạp thẻ | Không cần |
| `/ntx reload` | Tải lại cấu hình | `napthex.admin` |
| `/ntx top` | Cập nhật bảng xếp hạng | `napthex.admin` |
| `/ntx version` | Kiểm tra phiên bản | `napthex.admin` |

## 📊 Placeholders (PlaceholderAPI)

NapTheX đăng ký expansion với identifier `ntx`. Các placeholder dưới đây được xác nhận theo mã nguồn `NapTheXPlaceholder` và `NapTheXTop`.

### Tổng nạp

| Placeholder | Mô tả |
| :--- | :--- |
| `%ntx_total_alltime%` | Tổng giá trị giao dịch nạp trong toàn bộ thời gian |
| `%ntx_total_daily%` | Tổng giá trị giao dịch trong ngày hiện tại |
| `%ntx_total_weekly%` | Tổng giá trị giao dịch trong tuần hiện tại |
| `%ntx_total_monthly%` | Tổng giá trị giao dịch trong tháng hiện tại |
| `%ntx_total_year%` | Tổng giá trị giao dịch trong năm hiện tại |

### Bảng xếp hạng

Cú pháp:

- `%ntx_top_<period>_name_<rank>%`: Tên người chơi ở thứ hạng tương ứng.
- `%ntx_top_<period>_value_<rank>%`: Tổng giá trị giao dịch của người chơi ở thứ hạng tương ứng.

Các giá trị `<period>` được hỗ trợ:

| Kỳ | Giá trị |
| :--- | :--- |
| Toàn thời gian | `alltime` |
| Ngày | `daily` |
| Tuần | `weekly` |
| Tháng | `monthly` |
| Năm | `year` |

`<rank>` là thứ hạng từ `1` đến `10`.

Ví dụ:

```text
%ntx_top_alltime_name_1%
%ntx_top_alltime_value_1%
%ntx_top_daily_name_1%
%ntx_top_daily_value_1%
%ntx_top_weekly_name_1%
%ntx_top_weekly_value_1%
%ntx_top_monthly_name_1%
%ntx_top_monthly_value_1%
%ntx_top_year_name_1%
%ntx_top_year_value_1%
```

Lưu ý:

- Cần cài PlaceholderAPI để sử dụng các placeholder.
- Dữ liệu top được cập nhật theo chu kỳ cấu hình `placeholder-update`.
- Nếu chưa có dữ liệu cho thứ hạng được yêu cầu, placeholder top có thể trả về nguyên trạng hoặc không có kết quả tùy cách plugin khác xử lý placeholder.
- Các placeholder cũ `%ntx_top_name_1%` và `%ntx_top_value_1%` không được source hiện tại hỗ trợ.

## 🛠 Yêu cầu

- Java 8 trở lên.
- Minecraft Server 1.12-1.21+ (Hỗ trợ cả Folia).
- (Tùy chọn) [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/).

## 📞 Hỗ trợ

Tham gia [Discord hỗ trợ AnNgTv](https://discord.gg/5KvDH4UJcZ) để báo lỗi, hỏi đáp và thảo luận về các repository, mod và plugin.

Nhà cung cấp API: (trang web gạch thẻ mà bạn dùng).
