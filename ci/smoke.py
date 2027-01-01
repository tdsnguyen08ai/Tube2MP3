"""Chạy game trên máy ảo: đi qua mọi màn hình, để người chơi máy chơi thật vài màn, chụp lại."""
import re, subprocess, time
PKG = "vn.tds.nhocxuongtan"
out = open("smoke/report.txt", "w")
def say(s): print(s, flush=True); out.write(s + "\n"); out.flush()
def adb(*a, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=180)
    return r.stdout if binary else (r.stdout + r.stderr).decode(errors="replace")
def log(): return [l.split("NXT", 1)[1].split(": ", 1)[1].strip() for l in adb("logcat", "-d", "-s", "NXT:I").splitlines() if "NXT" in l and ": " in l]
def shot(n): open(f"smoke/{n}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))
def screen():
    s = [l for l in log() if l.startswith("SCREEN")]
    return s[-1] if s else ""
def tap(label):
    time.sleep(.6)
    m = re.search(re.escape(label) + r"@(-?\d+),(-?\d+)", screen())
    if not m: say(f"KHONG THAY {label} | {screen()[:200]}"); return
    adb("shell", "input", "tap", m.group(1), m.group(2)); time.sleep(1.2)
def go(what, level=0): adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity", "--es", "go", what, "--ei", "level", str(level)); time.sleep(1)
say(adb("install", "-r", "test.apk"))
say("quyen: " + " ".join(re.findall(r"android.permission.\w+", adb("shell", "dumpsys", "package", PKG))))
adb("logcat", "-G", "8M"); adb("logcat", "-c")
adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(8)
adb("shell", "input", "tap", "1200", "20"); shot("01-truyen")
tap("Tiếp"); shot("02-truyen"); tap("Tiếp"); shot("03-truyen"); tap("Tiếp"); time.sleep(4); shot("04-hoc")
size = list(map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])); W, H = max(size), min(size)
adb("shell", "input", "tap", str(W // 8), str(H * 3 // 4)); time.sleep(3.5)
adb("shell", "input", "tap", str(W * 7 // 8), str(H * 3 // 4)); time.sleep(4); shot("05-hoc-tan")
adb("shell", "input", "swipe", str(W // 2), str(H * 2 // 3), str(W // 2), str(H * 2 // 3), "2600"); time.sleep(5); shot("06-hoc-ngau"); tap("Mặt ngầu"); shot("07-gam"); time.sleep(5)
say("sau hoc: " + screen()[:160])
go("level", 3); time.sleep(6)
for i in range(5): shot(f"10-man4-{i}"); time.sleep(5)
time.sleep(50); shot("11-ket-qua"); say("man 4: " + screen()[:200]); tap("Màn tiếp"); time.sleep(2); tap("Tạm dừng"); shot("12-tam-dung"); tap("Thoát"); shot("13-ban-do")
for lv, name in ((4, "xe"), (19, "may")):
    go("level", lv)
    for i in range(16): time.sleep(5); shot(f"20-{name}-{i:02d}")
    time.sleep(8); shot(f"21-{name}-xong"); say(f"trum {name}: " + screen()[:200])
go("level", 12); time.sleep(20); shot("30-cho"); go("endless"); time.sleep(30); shot("31-vo-tan")
go("rich"); time.sleep(2); shot("40-trang-chu"); tap("Chơi"); shot("41-ban-do"); tap("Khu trước"); tap("Khó"); tap("Quay lại")
tap("Tủ đồ"); shot("42-tu-do"); tap("Mua Nón lá"); tap("Mua Kính mát"); tap("Mua Khăn choàng"); shot("43-da-mua"); tap("Nón lá"); tap("Quay lại"); shot("44-deo-do")
tap("Bạn bè"); shot("45-so-ban"); tap("Trang sau"); shot("46-so-ban"); tap("Quay lại"); tap("Cài đặt"); tap("Nhạc nền"); shot("47-cai-dat"); tap("Quay lại")
go("rest"); time.sleep(3); shot("48-nghi-mat"); time.sleep(20); tap("Chơi tiếp"); say("sau nghi: " + screen()[:80])
go("level", 2); time.sleep(3); adb("shell", "input", "keyevent", "3"); time.sleep(3); adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity"); time.sleep(3); say("mo lai: " + screen()[:60])
for l in log():
    if l.startswith("FPS"): say(l)
full = adb("logcat", "-d"); open("smoke/logcat.txt", "w").write("\n".join(l for l in full.splitlines() if re.search("AndroidRuntime|FATAL|nhocxuongtan|MediaPlayer|SoundPool", l))[-150000:])
say("CRASH" if "FATAL EXCEPTION" in full and PKG in full.split("FATAL EXCEPTION", 1)[1][:400] else "no crash")
