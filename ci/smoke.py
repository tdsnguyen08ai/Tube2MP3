"""Mở Sổ cuộc gọi trên máy ảo, bấm qua các màn hình, chụp lại và ghi log lỗi."""
import re, subprocess, time
import xml.etree.ElementTree as ET

PKG = "vn.tds.socuocgoi"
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


def typed(label, text):
    tap(label); adb("shell", "input", "text", text); time.sleep(1)

def back():
    adb("shell", "input", "keyevent", "4"); time.sleep(2)

def now(name):
    shot(name); say(f"{name}: " + " | ".join(texts()))

ROOT = "/sdcard/Recordings/Call"
FILES = ["Call recording Nguyen Van A_240115_143022.m4a", "Chi Hoa(0901234567)_20261230080500.m4a",
         "Anh Ba-2612291430.m4a", "Ghi am 1.m4a"]
say(adb("install", "-r", "test.apk"))
adb("shell", "mkdir", "-p", ROOT)
for name in FILES:
    adb("push", "mau.m4a", f"/sdcard/tmp.m4a"); adb("shell", f"mv /sdcard/tmp.m4a '{ROOT}/{name}'")
say(adb("shell", "ls", "-l", ROOT))
adb("logcat", "-c")
adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(8)
now("01-dat-pin")
typed("Mã PIN mới", "2468"); typed("Nhập lại mã PIN", "2468"); back(); tap("Đặt mã PIN"); time.sleep(4)
now("02-trong")
tap("Chọn thư mục"); time.sleep(4); now("03-chon-thu-muc")
if not tap("USE THIS FOLDER"):
    tap("Use this folder") or tap("SELECT")
time.sleep(2); now("03b-cho-phep")
tap("ALLOW") or tap("Allow"); time.sleep(8)
now("04-danh-sach")
typed("Tìm tên, số, ngày, ghi chú", "hoa"); now("05-tim"); tap("Xóa ô tìm"); back()
if tap("Chi Hoa"):
    now("06-chi-tiet")
    tap("Nghe"); time.sleep(4); tap("+10 giây"); tap("1,5x"); time.sleep(1); now("07-nghe")
    tap("Tạm dừng"); tap("Thêm ghi chú tại", exact=False); typed("Nội dung", "hen%sgap"); tap("Lưu")
    tap("Thêm nhãn"); typed("Tên nhãn", "Du%san"); tap("Lưu")
    tap("Đánh dấu quan trọng"); now("08-da-ghi-chu"); tap("Quay lại")
now("09-sau-ghi-chu")
if tap("Ghi am 1"):
    tap("Sửa tên, số, giờ"); now("10-sua"); typed("Tên", "X"); tap("Lưu"); now("10b-sua-xong"); tap("Quay lại")

# File mới tự hiện khi mở lại app; file bị xóa thì báo mất.
adb("push", "mau.m4a", "/sdcard/tmp.m4a"); adb("shell", f"mv /sdcard/tmp.m4a '{ROOT}/Moi(0911222333)_20261230100000.m4a'")
adb("shell", f"rm '{ROOT}/{FILES[0]}'")
adb("shell", "input", "keyevent", "3"); time.sleep(8)
adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity"); time.sleep(6)
now("11-file-moi")

tap("Ghi âm"); now("12-ghi-am"); tap("Ghi thử 10 giây"); now("13-xin-quyen"); tap("Tiếp tục"); time.sleep(2)
for _ in range(3):
    for label in ("While using the app", "WHILE USING THE APP", "Allow", "ALLOW"):
        if any(n.get("text") == label for n in nodes()):
            tap(label); break
time.sleep(4); now("14-dang-thu"); time.sleep(12); now("15-ket-qua-ngoai-cuoc-goi")

# Cuộc gọi giả lập: Android có tắt tiếng micro của app không?
say("call: " + adb("emu", "gsm", "call", "0987654321")); time.sleep(4)
adb("shell", "input", "keyevent", "5"); time.sleep(4); shot("16-cuoc-goi")
say("mode: " + " / ".join(re.findall(r"mMode\w*\s*[:=][^\n]*|- mode[^\n]*|Mode : [^\n]*", adb("shell", "dumpsys", "audio"))[:3]))
adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity"); time.sleep(3)
tap("Ghi âm"); tap("Bắt đầu ghi"); time.sleep(5); now("17-ghi-trong-cuoc-goi")
say("notif: " + " / ".join(re.findall(r"android.title=String \(([^)]*)\)", adb("shell", "dumpsys", "notification", "--noredact"))[:6]))
tap("Dừng"); time.sleep(3); now("18-ket-qua-trong-cuoc-goi")
adb("emu", "gsm", "cancel", "0987654321"); time.sleep(2)
tap("Mở và đặt tên"); now("19-ban-ghi"); tap("Xóa file"); now("20-xac-nhan"); tap("Xóa"); time.sleep(3); now("21-da-xoa"); tap("Đóng")

tap("Cài đặt"); now("22-cai-dat"); tap("30 ngày"); now("23-tu-xoa"); tap("Bật tự xóa"); time.sleep(3)
tap("Bật sao lưu"); now("24-sao-luu"); tap("Để sau")
tap("Cuộc gọi"); time.sleep(1); now("25-qua-han")
if tap("Xem và xóa"):
    now("26-xoa-file-goc"); tap("Xóa"); time.sleep(3); now("27-sau-xoa"); tap("Đóng")
say("files left: " + adb("shell", "ls", ROOT))
adb("shell", "cmd", "uimode", "night", "yes"); time.sleep(4); now("28-toi")
tap("Cài đặt"); tap("Khóa ngay"); time.sleep(2)
typed("Mã PIN", "1111"); tap("Mở"); time.sleep(3); now("29-sai-pin")
typed("Mã PIN", "2468"); tap("Mở"); time.sleep(3); now("30-mo-lai")
log = adb("logcat", "-d")
open("smoke/logcat.txt", "w").write("\n".join(l for l in log.splitlines() if re.search(r"AndroidRuntime|FATAL|socuocgoi", l))[-200000:])
say("CRASH" if "FATAL EXCEPTION" in log and PKG in log.split("FATAL EXCEPTION", 1)[1][:400] else "no crash")
