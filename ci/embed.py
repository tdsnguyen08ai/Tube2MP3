"""Đối chứng: trình phát nhúng báo gì khi chạy trong Chrome trên cùng mạng với máy ảo."""
import time
from selenium import webdriver

options = webdriver.ChromeOptions()
for arg in ("--headless=new", "--no-sandbox", "--autoplay-policy=no-user-gesture-required",
            "--host-resolver-rules=MAP vn.tds.tube2mp3 127.0.0.1"):
    options.add_argument(arg)
driver = webdriver.Chrome(options=options)
for host in ("localhost", "vn.tds.tube2mp3"):
    for video in ("UXqq0ZvbOnk", "WhWc3b3KhnY", "M7lc1UVf-VE", "aqz-KE-bpKQ"):
        driver.get(f"http://{host}:8000/{video}.html")
        time.sleep(12)
        inside = ""
        frames = driver.find_elements("tag name", "iframe")
        if frames:
            driver.switch_to.frame(frames[0])
            inside = driver.execute_script(
                "var e=document.querySelector('.ytp-error-content-wrap,.ytp-error');return e?e.innerText:''")
            driver.switch_to.default_content()
        print(host, video, "|", driver.title, "|", " ".join(inside.split())[:200], flush=True)
driver.quit()
