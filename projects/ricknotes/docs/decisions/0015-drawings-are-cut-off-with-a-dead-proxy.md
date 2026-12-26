# Drawings are cut off the network with a dead proxy, and can't make calls

Before a Lesson's drawing loads, `viewer/DrawingView` sends every web view of the app through the proxy `127.0.0.1:1`, with
no address exempt (AndroidX Webkit's `ProxyController`). An app may not listen on a port that low, so every connection
fails at once, and looking names up would be the proxy's job.
A script that runs before the page's own, in every frame, takes away `RTCPeerConnection`.

**Why:** the page is written by an AI and must reach nothing. The page's own policy, `setBlockNetworkLoads` and answering every
request from memory stop what the page loads. They don't stop `<link rel="preconnect">`: on 26 Dec 2026 the emulator's web
view still opened connections with all three in place. An address can carry data in its name.
A WebRTC call takes no proxy: with the proxy in place its UDP packets still came out, and a policy with `webrtc 'block'` changed nothing.

**Considered:**

- *Taking `preconnect` out of the page:* its scripts can put it back.
- *No network permission:* the app needs it for the receiver, and Android gives it to the whole app.

**Trade-offs:** one more library, and the proxy holds for the whole app. Drawings are its only web views. One that needs the
network would have to give this up first. A web view too old for it (none on Android 16) shows the still.

`DrawingOnDeviceTest.testThePageReachesNothing` tries each way out with a port of its own, and names the one that got through.
