"""Screenshots of the web demo while the autotest drives it (index.html?autotest=1&shots=1) via Chrome DevTools Protocol.
Usage: python web_src/shots.py <out_dir>   (expects the web/ folder served on 127.0.0.1:8766)"""
import base64, json, os, subprocess, sys, tempfile, time, urllib.request
import websocket
EDGE = os.environ.get("BROWSER", r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe")  # any Chromium
out = sys.argv[1]; os.makedirs(out, exist_ok=True)
prof = tempfile.mkdtemp()
br = subprocess.Popen([EDGE, "--headless=new", "--disable-gpu", "--remote-debugging-port=9333", f"--user-data-dir={prof}",
                       "--autoplay-policy=no-user-gesture-required", "--window-size=1280,900", "--mute-audio", "about:blank"])
time.sleep(2)
tabs = json.load(urllib.request.urlopen("http://127.0.0.1:9333/json"))
ws = websocket.create_connection([t for t in tabs if t["type"] == "page"][0]["webSocketDebuggerUrl"])
n = [0]
def call(method, **params):
    n[0] += 1; ws.send(json.dumps({"id": n[0], "method": method, "params": params}))
    while True:
        m = json.loads(ws.recv())
        if m.get("id") == n[0]: return m.get("result", {})
def ev(expr): return call("Runtime.evaluate", expression=expr, returnByValue=True).get("result", {}).get("value")
call("Emulation.setDeviceMetricsOverride", width=1280, height=900, deviceScaleFactor=1, mobile=False)
call("Page.navigate", url="http://127.0.0.1:8766/index.html?autotest=1&shots=1")
t0 = time.time()
while time.time() - t0 < 120:
    s = ev("window.__shot || (document.title.startsWith('AUTOTEST') ? document.title : '')")
    if s and s.startswith("AUTOTEST"): print(s); break
    if s:
        png = call("Page.captureScreenshot", format="png", clip={"x": 0, "y": 0, "width": 1280, "height": 900, "scale": 1})["data"]
        open(os.path.join(out, s + ".png"), "wb").write(base64.b64decode(png)); print("shot", s)
        ev("window.__shot = null")
    time.sleep(0.1)
ws.close(); br.kill()
