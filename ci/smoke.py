"""Mở app trên máy ảo, bấm qua các màn hình, chụp lại và ghi log lỗi."""
import re, subprocess, time
import xml.etree.ElementTree as ET

PKG = "vn.tds.tube2mp3"
report = open("smoke/report.txt", "w")

def say(text):
    print(text, flush=True)
    report.write(text + "\n")
    report.flush()

def adb(*args, binary=False):
    out = subprocess.run(["adb", *args], capture_output=True, timeout=180)
    return out.stdout if binary else (out.stdout + out.stderr).decode(errors="replace")

def shot(name):
    open(f"smoke/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))

def screen():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    return adb("shell", "cat", "/sdcard/ui.xml")

def nodes():
    raw = screen()
    start = raw.find("<?xml")
    try:
        found = list(ET.fromstring(raw[start:raw.rindex(">") + 1].encode()).iter("node"))
    except (ET.ParseError, ValueError):
        return []
    # Android hướng dẫn cách thoát toàn màn hình ở lần đầu, che mất app.
    for n in found:
        if n.get("text", "").upper() in ("GOT IT", "WAIT"):
            press(n)
            return nodes()
    return found

def press(node):
    a, b, c, d = map(int, re.findall(r"-?\d+", node.get("bounds")))
    adb("shell", "input", "tap", str((a + c) // 2), str((b + d) // 2))
    time.sleep(2)

def texts():
    return [n.get("text") for n in nodes() if n.get("text")]

def tap(label, exact=True, index=0):
    found = [n for n in nodes() if any(
        (n.get(k, "") == label) if exact else (label in n.get(k, "")) for k in ("text", "content-desc"))]
    if len(found) <= index:
        say(f"KHONG THAY: {label}")
        return False
    press(found[index])
    return True

def wait(seconds, *needles):
    end = time.time() + seconds
    while time.time() < end:
        now = " | ".join(texts())
        if any(n in now for n in needles):
            return True
        time.sleep(3)
    return False

say(adb("shell", "getprop", "ro.product.cpu.abilist"))
say(adb("install", "-r", "test.apk"))
adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
for name in ("READ", "WRITE"):
    adb("shell", "pm", "grant", PKG, f"android.permission.{name}_EXTERNAL_STORAGE")
# Android 9: đặt sẵn hai bài để thử phần nghe nhạc kể cả khi YouTube chặn máy của GitHub.
adb("shell", "mkdir", "-p", "/sdcard/Music/Tube2MP3")
for name in ("bai-thu", "bai-hai"):
    adb("push", f"{name}.mp3", f"/sdcard/Music/Tube2MP3/{name}.mp3")
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
        "-d", f"file:///storage/emulated/0/Music/Tube2MP3/{name}.mp3")
time.sleep(5)
say("media: " + adb("shell", "content", "query", "--uri", "content://media/external/audio/media",
                    "--projection", "_display_name:_data:duration")[:1500])
adb("logcat", "-c")
adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity")
time.sleep(25)
shot("1-tim-kiem")
say("start: " + " | ".join(texts()))
tap("Nghe nhạc"); time.sleep(2); shot("8-nghe-nhac"); say("library: " + " | ".join(texts()))
if tap("Phát"):
    time.sleep(6); shot("9-dang-phat")
    if tap("Thêm"):
        shot("9b-menu"); tap("Cắt đoạn làm nhạc chuông"); time.sleep(2); shot("10-cat")
        tap("Cắt và lưu"); say("cut ok: %s" % wait(90, "Đã lưu", "Không cắt")); shot("11-cat-xong")
        say("cut: " + " | ".join(texts())); tap("Đóng")
    tap("Tạo playlist"); time.sleep(1)
    tap("Tên playlist"); adb("shell", "input", "text", "Running"); shot("12-playlist")
    adb("shell", "input", "keyevent", "4"); time.sleep(2); say("dialog: " + " | ".join(texts())); tap("Tạo"); shot("12a-tao-xong")
    say("created: " + " | ".join(texts()))
    for row in (0, 1):
        tap("Thêm", index=row); tap("Thêm vào playlist"); tap("Running"); time.sleep(1)
    tap("Running"); time.sleep(1); tap("Sắp xếp"); shot("12b-sap-xep"); say("playlist: " + " | ".join(texts()))
    tap("Đưa xuống"); time.sleep(1); shot("12c-doi-cho"); say("swapped: " + " | ".join(texts()))
    tap("Tất cả (3)")
    # Thanh nhạc nhỏ là dòng tên bài nằm thấp nhất.
    names = [n for n in nodes() if n.get("text", "").startswith("bai-")]
    if names:
        press(max(names, key=lambda n: int(re.findall(r"\d+", n.get("bounds"))[1])))
        time.sleep(1); shot("12d-trinh-phat")
        tap("Tốc độ 1x"); tap("1,5x"); tap("Hẹn giờ tắt"); tap("15 phút"); time.sleep(2)
        shot("12e-toc-do"); say("player: " + " | ".join(texts())); tap("Thu nhỏ")
    tap("Tắt nhạc")
tap("Tìm kiếm")
if tap("Tìm trên YouTube hoặc dán link"):
    adb("shell", "input", "text", "blender%sopen%smovie")
    tap("Tìm")
    say("search ok: %s" % wait(120, "lượt xem", "Thử lại"))
    shot("2-ket-qua")
    say("results: " + " | ".join(texts()))
    tap("5-20 phút"); time.sleep(5); shot("2b-loc"); tap("Tất cả")
    if tap("lượt xem", exact=False):
        time.sleep(30)
        shot("3-xem")
        say("watch: " + " | ".join(texts()))
        tap("Lưu xem sau")
        if tap("Toàn màn hình", exact=True):
            time.sleep(4); texts(); time.sleep(1); shot("4-ngang")
            adb("shell", "input", "keyevent", "4"); time.sleep(4)
        shot("5-xem-doc")
        # Nghe nền: bấm nút rồi tắt màn hình trước khi tải xong (bản thử giả lượt tải 20 giây).
        tap("Nghe nền"); shot("5b-nghe-nen"); say("waiting: " + " | ".join(texts()))
        adb("shell", "input", "keyevent", "223")
        for after in (5, 40, 90):
            time.sleep(after)
            say("screen: " + " ".join(re.findall(r"mWakefulness=\w+", adb("shell", "dumpsys", "power"))))
            media = adb("shell", "dumpsys", "media_session")
            say("session: " + " / ".join(re.findall(r"state=PlaybackState \{[^}]{0,90}|description=[^\n]{0,90}", media)[:4]))
            services = adb("shell", "dumpsys", "activity", "services", PKG)
            say("foreground: " + " / ".join(re.findall(r"ServiceRecord\{[^}]*\}|isForeground=\w+", services)))
        adb("shell", "input", "keyevent", "224"); adb("shell", "wm", "dismiss-keyguard"); time.sleep(3)
        shot("5c-dang-nghe"); say("after: " + " | ".join(texts())); tap("Thu nhỏ")
tap("Tải xuống"); time.sleep(2); shot("6-tai-xuong")
say("download ok: %s" % wait(240, "Đã tải", "Thử tải lại"))
shot("7-tai-xong"); say("downloads: " + " | ".join(texts()))
# Yêu thích một bài rồi xóa file: phải hiện lại ở mục "Chưa có trên máy này", như khi đồng bộ sang máy mới.
tap("Tắt nhạc"); tap("Nghe nhạc"); time.sleep(2)
tap("Thêm"); tap("Yêu thích", index=0); shot("15-yeu-thich")
tap("Thêm"); tap("Xóa"); time.sleep(1); tap("Xóa"); time.sleep(2)
tap("Yêu thích"); time.sleep(1); shot("16-chua-co"); say("missing: " + " | ".join(texts()))
tap("Tìm kiếm"); time.sleep(1); tap("Xóa ô tìm"); shot("17-da-xem"); say("home: " + " | ".join(texts()))
tap("Đăng nhập"); time.sleep(1); shot("18-dang-nhap")
tap("Đăng nhập Google"); time.sleep(12); shot("19-google"); say("login: " + " | ".join(texts()))
adb("shell", "input", "keyevent", "4"); time.sleep(3); shot("20-sau-huy"); say("cancelled: " + " | ".join(texts()))
tap("Đóng")
adb("shell", "am", "start", "-a", "android.intent.action.SEND", "-t", "text/plain",
    "--es", "android.intent.extra.TEXT", "https://youtu.be/aqz-KE-bpKQ", "-n", f"{PKG}/.MainActivity")
time.sleep(25); shot("13-chia-se"); say("share: " + " | ".join(texts()))
adb("shell", "cmd", "uimode", "night", "yes"); time.sleep(4); shot("14-toi")
log = adb("logcat", "-d")
open("smoke/logcat.txt", "w").write("\n".join(
    l for l in log.splitlines() if re.search(r"AndroidRuntime|FATAL|tube2mp3|chromium|libpython|linker", l))[-200000:])
say("CRASH" if "FATAL EXCEPTION" in log and PKG in log.split("FATAL EXCEPTION", 1)[1][:400] else "no crash")
