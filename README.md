# Photo2DXF

App Android đo kích thước vật từ ảnh chụp và xuất đường viền ra **DXF** (cùng SVG, CSV) để đưa sang máy khắc laser hoặc phần mềm CAD.

Luồng làm việc: **ảnh → mm → DXF**.

- Gói: `com.vanphan.photo2dxf`
- Bản hiện tại: **1.3.1** (versionCode 5)
- Cần Android 10 trở lên
- Tải app: [`release/Photo2DXF_v1.3.1.apk`](release/Photo2DXF_v1.3.1.apk)

Dùng trên máy tính: mở `web/photo2dxf.html` bằng Chrome hoặc Edge (xem mục 2).

Photo2DXF là bản Android của tool web "Ảnh sang DXF" chạy trên máy tính. Khung app (trang HTML chạy trong WebView, cầu nối Java, camera Camera2) lấy theo app Soi lệch in (InLechApp).

---

## 1. Cài app

1. Chép file `Photo2DXF_v1.3.1.apk` vào điện thoại.
2. Mở file đó. Nếu máy hỏi, cho phép cài app từ nguồn này.
3. Lần đầu bấm **Chụp ảnh**, app hỏi quyền camera. Bấm **Cho phép**.

File APK là bản debug, ký bằng khóa debug. Nếu máy đã có bản cũ ký bằng khóa khác, gỡ bản cũ trước khi cài.

---

## 2. Dùng trên máy tính (PC)

File APK chỉ cài được trên Android. Trên máy tính, mở **file trang web** `web/photo2dxf.html` bằng Chrome hoặc Edge. App Android chạy chính file này bên trong, nên phần đo và xuất file giống hệt. Trang không cần internet và không cần cài gì.

### Lấy file

- Từ GitHub: mở `web/photo2dxf.html`, bấm **Download raw file**.
- Hoặc tải cả repo: nút **Code** → **Download ZIP**, giải nén, lấy `web/photo2dxf.html`.
- Bấm đúp vào file để mở. Nếu máy mở bằng trình duyệt khác, bấm chuột phải → **Open with** → Chrome hoặc Edge.

### Có và không có gì trên PC

| Chức năng | PC | Điện thoại |
|---|---|---|
| Mở ảnh, tách vùng, sửa đỉnh, thước, hiệu chuẩn | Có | Có |
| Xuất DXF, SVG, CSV, tỷ lệ xuất, bù biên | Có, vào thư mục Tải xuống của trình duyệt | Có, vào `Download/Photo2DXF` |
| So sánh 2 ảnh, tính lại tỷ lệ | Có | Có |
| Tự lưu, Lưu dự án, Mở dự án `.p2d` | Có | Có |
| Máy ảnh trong app (khóa nét, phơi sáng, chụp nháp) | Không | Có |

Trên PC dùng chuột và bàn phím: cuộn chuột để phóng to, kéo để dời ảnh, Ctrl+Z để hoàn tác. Khi sửa đỉnh: phím Delete xóa đỉnh, mũi tên nhích đỉnh.

### Cách làm nên dùng: chụp trên điện thoại, xử lý trên PC

1. Trên điện thoại: chụp ảnh A và ảnh B bằng máy ảnh trong app (khóa nét, zoom ×1.00), nhập Z đo bằng thước cho từng ảnh.
2. Bấm **Lưu dự án**. File `du_an_<ngày>_<giờ>.p2d` vào `Download/Photo2DXF`.
3. Gửi file `.p2d` sang máy tính qua Zalo, Drive hoặc cáp USB.
4. Trên máy tính: mở `photo2dxf.html`, bấm **Mở dự án…**, chọn file `.p2d`.
5. Chọn vùng, so sánh, xuất SVG hoặc DXF, rồi nhập vào LightBurn.

File `.p2d` giữ ảnh gốc cùng tiêu cự, kích thước cảm biến và khoảng nét đã khóa lấy từ Camera2. Vì vậy số mm trên PC giống trên điện thoại.

Nếu mở thẳng file JPEG trên PC (nút **Mở ảnh…**), trang chỉ đọc được EXIF:
- Kích thước cảm biến là số suy ra từ tiêu cự quy đổi 35 mm, kém chính xác hơn.
- Không còn thông tin nét đã khóa.
- Kiểm tra lại f, zoom, bề rộng cảm biến ở mục **Khoảng cách & tỉ lệ**, hoặc hiệu chuẩn bằng thước.

### Lưu ý

- **Tự lưu nằm trong trình duyệt.** Mở lại trang bằng đúng trình duyệt đó, đúng đường dẫn file đó thì tiếp tục được. Đổi trình duyệt, chuyển file sang thư mục khác hoặc xóa dữ liệu duyệt web thì mất bản tự lưu. Bấm **Lưu dự án** để giữ một file riêng.
- File xuất vào thư mục Tải xuống. Nếu trình duyệt hỏi chỗ lưu, chọn thư mục bạn muốn.
- Bản tự lưu trên PC và trên điện thoại là hai bản riêng. Muốn chuyển qua lại, dùng file `.p2d`.

## 3. Cách đo

### Bước 1: Lấy ảnh

Có ba cách:

- **Chụp ảnh**: mở máy ảnh ngay trong app. Đây là cách cho số đo chuẩn nhất (xem mục 4).
- **Thư viện…**: chọn ảnh có sẵn. App đọc EXIF (tiêu cự, zoom số, tiêu cự quy đổi 35 mm) để tính kích thước cảm biến.
- Từ app Thư viện hoặc Google Photos, bấm **Chia sẻ**, chọn **Photo2DXF**.

Ảnh gửi qua Zalo hoặc Messenger thường mất EXIF. Khi đó dùng file gốc trong `DCIM/Camera`, hoặc nhập thông số camera bằng tay.

Muốn thử app khi chưa có ảnh: bấm **Dùng ảnh mẫu**. Số mm trên ảnh mẫu không phải số đo thật.

### Bước 2: Nhập khoảng cách Z

Ở mục **Khoảng cách & tỉ lệ**, nhập **Z**: khoảng cách từ camera đến mặt vật, tính bằng mm. Đo Z bằng thước.

- Z sai 1 % thì mọi kích thước sai 1 %.
- Để ô **Dùng công thức thấu kính mỏng (Z − f)** bật khi chụp gần.
- **Hiệu chuẩn bằng chiều dài thật**: dùng công cụ **Thước** đo một đoạn đã biết chiều dài, nhập chiều dài thật. App tự sửa tỉ lệ. Cách này chính xác hơn đo Z bằng tay.

Công thức app dùng: `mm/px = (Z − f) / f_px`, với `f_px = f × cạnh dài ảnh (px) / bề rộng cảm biến (mm) × zoom`.

- Để ô **Dùng công thức thấu kính mỏng (Z − f)** bật cho mọi ảnh. Nếu tắt, ở Z = 100 mm kích thước ra to hơn thật khoảng 5 %.
- Ảnh chụp bằng máy ảnh trong app có ô **Tính theo nét đã khóa lúc chụp**. Khi nét khóa ở một khoảng (ví dụ 100 mm) mà vật ở khoảng khác (ví dụ 90 mm), app dùng công thức `mm/px = Z × (Zf − f) / (Zf × f_px)`, với Zf là khoảng nét lúc khóa. Ví dụ trên: kích thước lớn hơn 0,56 % so với công thức thường.
- Nếu Z nằm ngoài vùng nét của chỗ đã khóa, app cảnh báo ảnh có thể bị mờ.

### Bước 3: Tách vùng

- **Đũa thần**: chạm vào vùng cần lấy. App lấy vùng có màu gần giống quanh điểm chạm.
- **Khung + ngưỡng**: kéo một khung, app tách hình theo ngưỡng sáng tối. Chọn **Tự chọn** để app tự lấy ngưỡng.
- Một ngón kéo để dời ảnh, hai ngón chụm để phóng to.

### Bước 4: Sửa đường viền

- **Sửa đỉnh**: chạm một đỉnh rồi kéo. Bấm **Xóa đỉnh** để xóa đỉnh đang chọn.
- **Vẽ tay**: chạm từng điểm, bấm **Đóng đường** để khép vùng.
- **Xóa vùng**, **Hoàn tác**.
- Ô **Số đo** trên thanh công cụ (vuốt ngang để thấy) bật hoặc tắt nhãn số trên ảnh. Mặc định tắt để không che biên. Kích thước vẫn xem được ở danh sách **Vùng đã chọn**.

### Bước 5: Xuất file

- **Tỷ lệ xuất (%)**: phóng to hoặc thu nhỏ mọi hình quanh tâm khi xuất, sau khi bù biên. Để 100 % là xuất đúng kích thước đo được. Nét đứt trên ảnh cho xem trước.

- **Tải DXF / SVG / CSV**: lưu vào `Download/Photo2DXF`. File SVG nhập vào LightBurn đúng chiều khi để mặc định (ô **Trục Y hướng lên** bật). File DXF dạng R12 (AC1009), mở được bằng hầu hết phần mềm CAD và phần mềm laser.
- **Gửi file vừa lưu**: chuyển file qua Zalo, Gmail, Drive.
- **Chép DXF**: chép nội dung DXF vào bộ nhớ tạm.

### Lưu dự án

- **Tự lưu:** ảnh A, B, các vùng, thước, Z và thông số, cài đặt so sánh và xuất file được lưu trong app vài giây một lần, và khi app chuyển xuống nền. Đóng app (hoặc Android tự đóng app) rồi mở lại, app tiếp tục đúng chỗ cũ.
- **Lưu dự án**: ghi một file `du_an_<ngày>_<giờ>.p2d` vào `Download/Photo2DXF`. File chứa cả hai ảnh gốc (khoảng 9 MB cho hai ảnh 12 MP), gửi qua Zalo hoặc Drive được.
- **Mở dự án…**: chọn file `.p2d` để mở lại.
- **Dự án mới**: xóa ảnh và vùng đang có khỏi app. File đã lưu không bị xóa.

---

## 4. Máy ảnh trong app

Bấm **Chụp ảnh** để mở máy ảnh. Máy ảnh dùng Camera2, giống app Soi lệch in.

1. Ở góc trên, chọn chụp vào **Ảnh A** hoặc **Ảnh B**.
2. Đặt điện thoại thẳng góc với mặt vật, trên giá cố định. Để zoom **×1.00**.
3. Chờ hình nét, bấm **Khóa phơi sáng, nét, màu**. Chip trên hình chuyển từ **chưa khóa** sang **ĐÃ KHÓA**.
   - Khi nét đã khóa, độ phóng của ảnh không đổi giữa các lần chụp.
   - Lúc mở lại máy ảnh, trạng thái khóa vẫn giữ.
   - Bấm **Trả về tự động** để bỏ khóa.
4. Chọn **Hẹn giờ** (mặc định 3 giây) để tay không làm rung máy. Bấm **Chụp**.
5. App chụp một tấm nháp và bỏ đi, rồi chụp tấm thật. Tấm đầu sau khi khóa hay bị lệch nét.
6. Ảnh JPEG (4096 × 3072 trên Moto g86) lưu ở `Pictures/Photo2DXF` và nạp thẳng vào ô đã chọn.

Ưu điểm so với ảnh từ app Camera của máy:

- Tiêu cự và kích thước cảm biến lấy thẳng từ Camera2, không phải đoán từ EXIF.
- Chống rung quang học (OIS) và chống rung điện tử được tắt, nên ảnh không bị dịch.
- Phơi sáng, nét, cân bằng trắng giữ nguyên giữa các lần chụp.

Các chức năng khác:

- **Hiện mờ ảnh A**: phủ ảnh A lên hình camera để đặt vật đúng chỗ cũ khi chụp ảnh B.
- **Chỉnh tay**: phơi sáng, ISO, bù sáng, khoảng nét, cân bằng trắng, zoom, đổi camera, đèn.
- Dưới hình camera có dòng "Camera đang nét ở khoảng … mm". Ở mục EXIF của ảnh đã chụp có nút **Dùng làm Z**. Nút này đặt Z theo khoảng nét của camera.
  - Đây chỉ là số gần đúng. Nhiều máy (kể cả Moto g86) báo khoảng nét chưa hiệu chuẩn.
  - Vẫn nên đo Z bằng thước hoặc hiệu chuẩn bằng vật đã biết kích thước.
- Nút **← Đóng** hoặc nút Back của máy đóng máy ảnh.

---

## 5. So sánh 2 ảnh (vòng lặp chụp – khắc – chỉnh)

1. Ảnh A là hình gốc: chọn các vùng rồi tải DXF hoặc SVG. Nếu muốn bù độ rộng tia laser, nhập **Bù biên**.
2. Khắc laser lên vật, chụp ảnh sản phẩm vào ô **Ảnh B** (cùng Z).
3. Ở ảnh B dùng **Khung + ngưỡng** với **Tự chọn** để lấy hình khắc.
4. Qua tab **So sánh 2 ảnh**, bấm **Tự căn theo tâm vùng** để hai ảnh trùng nhau, rồi xem sai số.
5. Bấm **Sửa A trên nền B**: ảnh B chồng lên ảnh A. Bật **Đảo sáng/tối** nếu cần, dùng **Sửa đỉnh** kéo viền A cho khớp.
6. Khung **Tính lại tỷ lệ để xuất file** cho biết:
   - sản phẩm bằng bao nhiêu % hình gốc, tính theo kích thước các vùng và theo khoảng cách tâm các vùng;
   - biên nở thêm bao nhiêu mm mỗi cạnh (cần ít nhất 2 vùng có kích thước khác nhau rõ);
   - tỷ lệ xuất và bù biên đề xuất. Bấm **Đặt và mở tab xuất ảnh A** rồi xuất lại file.
   App tính từ tỷ lệ và bù biên đang đặt, nên lặp lại vài lần thì số về gần 100 %. Chỉ dùng khi file khắc lần trước được xuất với đúng các cài đặt đang có.
7. Ảnh A và B phải đổi ra mm theo cùng một cách: cùng bật công thức thấu kính mỏng, Z đo bằng thước. App cảnh báo khi hai ảnh dùng công thức khác nhau.
8. Lặp lại cho đến khi sai số đạt yêu cầu.

Mẹo: chụp hai lần cùng một vật để biết sai số lặp lại. Hoặc bấm **Nhân bản A → B** rồi đổi Z ở B để xem kết quả đổi bao nhiêu khi Z sai.

---

## 6. Cấu trúc mã nguồn

| Đường dẫn | Nội dung |
|---|---|
| `web/photo2dxf.html` | Toàn bộ giao diện và xử lý ảnh (HTML + JS, một file). **Sửa ở đây.** |
| `app/src/main/assets/index.html` | Bản chép của `web/photo2dxf.html`, đóng vào APK. |
| `app/src/main/java/com/vanphan/photo2dxf/MainActivity.java` | Vỏ WebView trong suốt đặt trên khung camera. Phục vụ trang từ `https://appassets.androidplatform.net/`, chọn ảnh, lưu file, cầu nối JS `AndroidApp`. |
| `app/src/main/java/com/vanphan/photo2dxf/NativeCamera.java` | Camera Camera2: hình xem trước bằng TextureView, khóa AE/AF/AWB, tắt OIS, chụp JPEG, trả thông số camera. |
| `app/src/main/res/` | Biểu tượng app (vector). |
| `release/` | File APK đã build. |

File dự án `.p2d` là JSON: `{app:"Photo2DXF", ver:1, saved, ui, slots:{A,B}}`. Mỗi ảnh có `img` (JPEG gốc dạng data URL), `p` (Z, f, cảm biến, zoom, thấu kính mỏng, nét khóa), `cam` (thông số Camera2), `sources`, `regions` (`raw`, `poly`), `rulers`. Mảng số lưu dạng `{"$ta":"Float64Array","d":[...]}`. Bản tự lưu nằm trong IndexedDB `photo2dxf` (khóa `meta`, `imgA`, `imgB`).

Cầu nối `AndroidApp` (JS gọi Java):

- File: `saveFile(name, mime, base64)`, `shareLast()`, `copyText(text)`, `sharedName()`, `sharedDone()`.
- Camera: `camStart(json)`, `camStop()`, `camRect(x, y, w, h)`, `camSet(json)`, `camPhoto(id, opts)`, `camState()`.
- Java gửi sự kiện camera về JS qua `window.__camEv({t: 'state' | 'opened' | 'err' | 'photo', ...})`.
- Ảnh chụp đọc qua đường `/_cam/<tên file>`. Ảnh được chia sẻ vào app đọc qua `/_shared/img`.

---

## 7. Build

Cần: JDK 17, Android SDK (compileSdk 34), Gradle 9.x (Android Gradle Plugin 9.4.1).

Tạo file `local.properties` ở thư mục gốc (file này không đưa lên Git):

```
sdk.dir=C\:/Users/<tên>/AppData/Local/Android/Sdk
```

Build và cài (Git Bash trên Windows):

```bash
export JAVA_HOME="/c/Program Files/Java/jdk-17"; export PATH="$JAVA_HOME/bin:$PATH"
cp web/photo2dxf.html app/src/main/assets/index.html
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

APK ra ở `app/build/outputs/apk/debug/app-debug.apk`.

Gỡ lỗi:

- Bản debug bật gỡ lỗi WebView. Mở `chrome://inspect` trên máy tính, hoặc chạy `adb forward tcp:9333 localabstract:webview_devtools_remote_<pid>`.
- Cấp quyền camera không cần bấm trên máy: `adb shell pm grant com.vanphan.photo2dxf android.permission.CAMERA`.
- Nếu `adb install` báo lỗi trống khi cáp USB chập chờn, đẩy file lên máy rồi cài bằng `pm`:
  ```bash
  adb push app-debug.apk /data/local/tmp/p.apk && adb shell pm install -r /data/local/tmp/p.apk
  ```
  Sau khi cài, kiểm tra kích thước file APK trên máy (`adb shell pm path com.vanphan.photo2dxf`). Một lần cài lỗi trước đó có thể chạy xong muộn và đè bản cũ lên bản mới.

---

## 8. Đã thử trên Moto g86 power 5G (23/12/2026)

- Mở app, ảnh mẫu, Đũa thần bằng chạm. Xuất DXF, SVG, CSV vào `Download/Photo2DXF`. File DXF giữ đuôi `.dxf`, mở được dạng R12.
- Chọn ảnh qua Google Photos: đọc đủ EXIF (f 4,81 mm; tiêu cự quy đổi 35 mm là 26 mm, suy ra cảm biến 6,40 mm).
- Máy ảnh trong app (bản 1.2):
  - Camera 0 (camera sau): f 4,81 mm, cảm biến 6,554 × 4,915 mm, ảnh 4096 × 3072.
  - Sau khi khóa: phơi sáng tay, nét tay, cân bằng trắng khóa.
  - Chụp vào ảnh A: ảnh 3072 × 4096 nạp đúng, f = 4,81 mm, cảm biến 6,5536 mm, zoom 1. Ở Z = 120 mm, mỗi pixel bằng 0,0383 mm.
  - Mở lại máy ảnh vẫn giữ khóa. Nút Back đóng máy ảnh, không thoát app.

---

- Bản 1.3: tự lưu và mở lại sau khi app bị đóng hẳn (kể cả khi Android tự đóng app lúc mở bộ chọn file). Lưu dự án 8,9 MB vào Download/Photo2DXF. Bộ chọn file của **Mở dự án…** hiện mọi loại file.

## 9. Việc nên làm tiếp

- Ảnh chọn qua Google Photos có tên dạng số (ví dụ `12636.jpg`), nên tên file xuất cũng theo tên đó.
- Hiệu chỉnh méo ống kính khi cần đo chính xác ở mép ảnh.
- Build bản release ký bằng khóa riêng.

---

## 10. Lịch sử phiên bản

- Trang web (chưa build APK mới): ghi chú tự lưu ghi đúng chỗ lưu khi chạy trên PC. README thêm mục dùng trên PC.
- **1.3.1** (23/12/2026): trả cách ghi SVG về như bản 1.2. Bản 1.3 lật trục Y của SVG khi bật **Trục Y hướng lên**, làm hình bị lật khi nhập vào LightBurn.

- **1.3** (23/12/2026)
  - Tự lưu phiên làm việc, mở lại app là tiếp tục. Lưu và mở file dự án `.p2d`. Nút **Dự án mới**.
  - Ô **Tỷ lệ xuất (%)**. Tab So sánh tính tỷ lệ sản phẩm / hình gốc và đề xuất tỷ lệ xuất, bù biên.
  - Tính đúng tỷ lệ khi nét khóa ở khoảng khác Z. Cảnh báo ảnh ngoài vùng nét, cảnh báo tắt công thức thấu kính mỏng, cảnh báo A và B tính theo hai cách khác nhau.

- **1.2** (23/12/2026)
  - Thêm máy ảnh Camera2 ngay trong app: khóa phơi sáng, nét, màu; tắt chống rung; chụp nháp; hẹn giờ; phủ mờ ảnh A.
  - Thông số đổi ra mm lấy từ Camera2.
  - Gợi ý Z theo khoảng nét.
  - Bỏ đường mở app Camera của máy.
- **1.1** (23/12/2026): tắt nhãn số (số vùng và kích thước mm) vẽ trên ảnh vì che mất biên. Bật lại bằng ô **Số đo**.
- **1.0** (23/12/2026): bản đầu tiên. Chuyển tool web "Ảnh sang DXF" thành app Android, thêm thao tác chạm, lưu và chia sẻ file.
