#!/usr/bin/env python3
"""End-to-end smoke test: acts like a phone's DLNA controller against Beam on an emulator.

Assumes `adb forward tcp:49152 tcp:49152` and a media server on the host reachable from
the emulator at 10.0.2.2:8000. Saves screenshots to ./shots and exits non-zero on failure.
"""
import html
import os
import re
import subprocess
import sys
import time
import urllib.request

BASE = "http://127.0.0.1:49152"
MEDIA = "http://10.0.2.2:8000"
AVT = "urn:schemas-upnp-org:service:AVTransport:1"
RC = "urn:schemas-upnp-org:service:RenderingControl:1"
SHOTS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "shots")
failures = []


def adb(*args, capture=False):
    r = subprocess.run(["adb", *args], capture_output=True)
    return r.stdout if capture else r.returncode


def shot(name):
    os.makedirs(SHOTS, exist_ok=True)
    with open(os.path.join(SHOTS, name + ".png"), "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", capture=True))
    print(f"  screenshot {name}.png")


def check(cond, msg):
    print(("  PASS " if cond else "  FAIL ") + msg)
    if not cond:
        failures.append(msg)


def soap(service, path, action, args=""):
    body = (
        '<?xml version="1.0" encoding="utf-8"?>'
        '<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" '
        's:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>'
        f'<u:{action} xmlns:u="{service}"><InstanceID>0</InstanceID>{args}</u:{action}>'
        "</s:Body></s:Envelope>"
    ).encode()
    req = urllib.request.Request(
        BASE + path, data=body, method="POST",
        headers={"Content-Type": 'text/xml; charset="utf-8"', "SOAPACTION": f'"{service}#{action}"'},
    )
    with urllib.request.urlopen(req, timeout=10) as r:
        return r.read().decode()


def avt(action, args=""):
    return soap(AVT, "/AVTransport/control", action, args)


def field(xml, name):
    m = re.search(rf"<{name}>(.*?)</{name}>", xml, re.S)
    return html.unescape(m.group(1)) if m else None


def state():
    return field(avt("GetTransportInfo"), "CurrentTransportState")


def wait_state(want, timeout=30):
    end = time.time() + timeout
    s = None
    while time.time() < end:
        try:
            s = state()
            if s == want:
                return True
        except Exception as e:  # server may still be starting
            s = repr(e)
        time.sleep(1)
    print(f"  last state: {s}")
    return False


def didl(title, upnp_class, mime, url, extra=""):
    x = (
        '<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" '
        'xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">'
        f'<item id="1" parentID="0" restricted="1"><dc:title>{title}</dc:title>{extra}'
        f"<upnp:class>{upnp_class}</upnp:class>"
        f'<res protocolInfo="http-get:*:{mime}:*">{url}</res></item></DIDL-Lite>'
    )
    return html.escape(x)


def cast(url, meta):
    avt("SetAVTransportURI", f"<CurrentURI>{html.escape(url)}</CurrentURI><CurrentURIMetaData>{meta}</CurrentURIMetaData>")
    avt("Play", "<Speed>1</Speed>")


def airplay_info():
    """GET /info the way an iPhone does before connecting; returns the raw response."""
    import socket
    sock = socket.create_connection(("127.0.0.1", 7000), timeout=5)
    sock.sendall(b"GET /info RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: AirPlay/690.7.1\r\n\r\n")
    data = b""
    try:
        while True:
            chunk = sock.recv(65536)
            if not chunk:
                break
            data += chunk
            if b"bplist00" in data and len(data) > 400:
                break
    except socket.timeout:
        pass
    sock.close()
    return data


def check_airplay():
    print("== airplay")
    api = int(adb("shell", "getprop", "ro.build.version.sdk", capture=True).decode().strip() or 0)
    if api < 24:
        print("  skip: AirPlay needs Android 7.0+")
        return
    resp = b""
    for _ in range(15):
        try:
            resp = airplay_info()
            if resp:
                break
        except Exception as e:
            print("  waiting for AirPlay:", repr(e))
        time.sleep(2)
    check(resp.startswith(b"RTSP/1.0 200"), "AirPlay /info answers 200: " + repr(resp[:40]))
    check(b"bplist00" in resp, "AirPlay /info returns a binary plist")
    log = adb("logcat", "-d", "-s", "BeamAirPlay", capture=True).decode(errors="replace")
    check("AirPlay receiver" in log, "AirPlay receiver started (logcat)")
    for line in log.splitlines()[-6:]:
        print("   ", line)


def main():
    print("== launch")
    adb("shell", "am", "start", "-n", "com.beam.tv/.ui.home.MainActivity")
    time.sleep(10)
    shot("01-home")

    print("== device description")
    desc = None
    for _ in range(30):
        try:
            desc = urllib.request.urlopen(BASE + "/description.xml", timeout=5).read().decode()
            break
        except Exception:
            time.sleep(2)
    check(desc is not None and "MediaRenderer:1" in desc, "description.xml served")
    if desc is None:
        return
    check("<friendlyName>" in desc, "friendlyName present: " + str(field(desc, "friendlyName")))
    for scpd in ["/AVTransport/scpd.xml", "/RenderingControl/scpd.xml", "/ConnectionManager/scpd.xml"]:
        body = urllib.request.urlopen(BASE + scpd, timeout=5).read().decode()
        check("<actionList>" in body, f"{scpd} served")
    sink = field(soap("urn:schemas-upnp-org:service:ConnectionManager:1", "/ConnectionManager/control", "GetProtocolInfo").replace("<InstanceID>0</InstanceID>", ""), "Sink")
    check(sink is not None and "video/mp4" in sink, "GetProtocolInfo lists video/mp4")
    check(state() == "NO_MEDIA_PRESENT", "initial state NO_MEDIA_PRESENT")

    check_airplay()

    print("== video")
    cast(f"{MEDIA}/video.mp4", didl("山间湖泊 · 测试视频", "object.item.videoItem", "video/mp4", f"{MEDIA}/video.mp4"))
    time.sleep(1.5)
    shot("02-video-loading")
    check(wait_state("PLAYING", 40), "video reaches PLAYING")
    time.sleep(1)
    shot("03-video-playing")
    time.sleep(5)
    pos = field(avt("GetPositionInfo"), "RelTime")
    dur = field(avt("GetPositionInfo"), "TrackDuration")
    check(pos not in (None, "0:00:00"), f"position advances (RelTime={pos}, duration={dur})")
    avt("Pause")
    check(wait_state("PAUSED_PLAYBACK", 10), "pause -> PAUSED_PLAYBACK")
    avt("Seek", "<Unit>REL_TIME</Unit><Target>00:00:20</Target>")
    time.sleep(2)
    pos = field(avt("GetPositionInfo"), "RelTime")
    check(pos is not None and pos.startswith("0:00:2"), f"seek to 20s (RelTime={pos})")
    shot("04-video-paused")
    soap(RC, "/RenderingControl/control", "SetVolume", "<Channel>Master</Channel><DesiredVolume>40</DesiredVolume>")
    vol = field(soap(RC, "/RenderingControl/control", "GetVolume", "<Channel>Master</Channel>"), "CurrentVolume")
    check(vol is not None and abs(int(vol) - 40) <= 10, f"volume set (CurrentVolume={vol})")
    avt("Play", "<Speed>1</Speed>")
    check(wait_state("PLAYING", 10), "resume -> PLAYING")

    print("== remote keys")
    focus = adb("shell", "dumpsys", "window", capture=True).decode(errors="replace")
    focus = next((l.strip() for l in focus.splitlines() if "mCurrentFocus" in l), "?")
    print("  focus:", focus)
    adb("shell", "input", "keyevent", "DPAD_CENTER")
    check(wait_state("PAUSED_PLAYBACK", 10), "remote OK key pauses")
    adb("shell", "input", "keyevent", "DPAD_CENTER")
    check(wait_state("PLAYING", 10), "remote OK key resumes")

    print("== stop")
    avt("Stop")
    check(wait_state("STOPPED", 10), "stop -> STOPPED")
    check(wait_state("NO_MEDIA_PRESENT", 15), "player closes after stop")

    print("== photo")
    cast(f"{MEDIA}/photo.jpg", didl("海边日出", "object.item.imageItem.photo", "image/jpeg", f"{MEDIA}/photo.jpg"))
    time.sleep(6)
    shot("05-photo")
    check(state() == "PLAYING", "photo shows (state PLAYING)")

    print("== music")
    cast(f"{MEDIA}/music.mp3", didl("夏夜晚风", "object.item.audioItem.musicTrack", "audio/mpeg", f"{MEDIA}/music.mp3",
                                     "<upnp:artist>示例歌手</upnp:artist><upnp:album>测试专辑</upnp:album>"))
    check(wait_state("PLAYING", 30), "music reaches PLAYING")
    time.sleep(3)
    shot("06-music")

    print("== back to home, open settings")
    adb("shell", "input", "keyevent", "BACK")
    check(wait_state("NO_MEDIA_PRESENT", 10), "back key ends cast")
    time.sleep(2)
    shot("07-home-after")
    for _ in range(3):
        adb("shell", "input", "keyevent", "DPAD_RIGHT")
        time.sleep(0.6)
    shot("08-home-focus-settings")
    adb("shell", "input", "keyevent", "DPAD_CENTER")
    time.sleep(2)
    shot("09-settings")
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(1)
    adb("shell", "input", "keyevent", "DPAD_LEFT")
    adb("shell", "input", "keyevent", "DPAD_LEFT")
    adb("shell", "input", "keyevent", "DPAD_LEFT")
    adb("shell", "input", "keyevent", "DPAD_CENTER")
    time.sleep(2)
    shot("10-guide")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        failures.append(f"exception: {e!r}")
        print("  FAIL", repr(e))
    log = adb("logcat", "-d", capture=True).decode(errors="replace")
    lines = log.splitlines()
    # Only our own process counts: system apps on CI images crash on their own sometimes.
    crashes = [
        lines[i + 1] for i, l in enumerate(lines[:-1])
        if "FATAL EXCEPTION" in l and "Process: com.beam.tv" in lines[i + 1]
    ] + [l for l in lines if ">>> com.beam.tv <<<" in l]
    with open(os.path.join(SHOTS, "logcat.txt"), "w") as f:
        f.write(log)
    for c in crashes:
        print("   ", c)
    check(not crashes, "no Beam crashes in logcat (Java or native)")
    print(f"\n{len(failures)} failure(s)")
    for f in failures:
        print(" -", f)
    sys.exit(1 if failures else 0)
