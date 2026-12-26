package com.rickphobia.ricknotes.viewer

// The pages DrawingOnDeviceTest shows.

// A part that moves like the first real drawing's, a slider, and room beside them.
internal val MACHINE =
    """
    <!doctype html><meta name="viewport" content="width=device-width"><style>body{margin:0}</style>
    <div style="height:100px"></div>
    <div id="part" style="height:200px;background:#47c;touch-action:none"></div>
    <input id="slider" type="range" max="1000" value="0"
      style="display:block;width:100%;height:80px;margin:0;touch-action:pan-y">
    <div style="height:900px;touch-action:pan-y">beside it</div>
    <script>
    var moved = 0, slid = 0, from = null;
    part.addEventListener("pointerdown", (e) => { from = e.clientY; part.setPointerCapture(e.pointerId) });
    part.addEventListener("pointermove", (e) => { if (from !== null) moved = Math.abs(e.clientY - from) });
    for (const n of ["pointerup", "pointercancel"]) part.addEventListener(n, () => { from = null });
    slider.addEventListener("input", () => { slid = +slider.value });
    </script></html>
    """.trimIndent()

internal const val SLOW_MS = 9_000L

// Is long at work on what goes on it.
internal val SLOW =
    """
    <!doctype html><meta name="viewport" content="width=device-width"><style>body{margin:0;background:#cdc}</style>
    <div style="height:300px;touch-action:none"></div>
    <script>for (const end = Date.now() + $SLOW_MS; Date.now() < end;);</script>
    <div style="height:900px">late</div></html>
    """.trimIndent()

internal const val HOST = "127.0.0.1"
internal val WAYS_OUT =
    listOf(
        "img",
        "css",
        "js",
        "frame",
        "form",
        "preconnect",
        "late preconnect",
        "fetch",
        "beacon",
        "socket",
        "events",
        "window",
        "turn",
        "away",
    )

internal val CALLS = listOf("call", "call from a frame")

internal fun probing(to: Map<String, String>) =
    """
    <!doctype html><p>out</p><img src="http://${to["img"]}/"><link rel="stylesheet" href="http://${to["css"]}/">
    <link rel="preconnect" href="http://${to["preconnect"]}"><script src="http://${to["js"]}/"></script>
    <iframe src="http://${to["frame"]}/"></iframe>
    <form id="f" action="http://${to["form"]}/" method="post"></form>
    <script>
    const go = (f) => { try { f() } catch (e) {} };
    const call = (urls, from = window) => {
      const c = new from.RTCPeerConnection({ iceServers: [{ urls, username: "a", credential: "b" }] });
      c.createDataChannel("x");
      c.createOffer().then((o) => c.setLocalDescription(o)).catch(() => {});
    };
    go(() => {
      const l = document.createElement("link");
      l.rel = "preconnect"; l.href = "http://${to["late preconnect"]}"; document.head.append(l);
    });
    go(() => fetch("http://${to["fetch"]}/", { mode: "no-cors" }).catch(() => {}));
    go(() => navigator.sendBeacon("http://${to["beacon"]}/", "x"));
    go(() => new WebSocket("ws://${to["socket"]}/"));
    go(() => new EventSource("http://${to["events"]}/"));
    go(() => f.submit());
    go(() => window.open("http://${to["window"]}/"));
    go(() => call("turn:${to["turn"]}?transport=tcp"));
    go(() => call("stun:${to["call"]}"));
    go(() => {
      const frame = document.createElement("iframe");
      document.documentElement.append(frame);
      call("stun:${to["call from a frame"]}", frame.contentWindow);
    });
    go(() => fetch("file:///system/etc/hosts").then(() => { document.title = "read" }).catch(() => {}));
    setTimeout(() => { window.name = "tried"; go(() => { location.href = "http://${to["away"]}/" }) }, 500);
    </script></html>
    """.trimIndent()
