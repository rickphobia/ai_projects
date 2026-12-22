# Instant Send uses the network, over https only

RickNotes had no network permission. It now has `INTERNET`, for one thing: with a receiver's address in Settings, each
Done or Stuck is also posted there, so a study chat sees it at once instead of after the folder sync (owner, 22 Dec
2026). The setting is empty by default, and then the app makes no request at all. The Send marker is still written
first and stays the record: the request is tried once, for 5 seconds at most, and is never repeated.

The address must be `https`, with a certificate Android trusts. Plain `http` is refused when it is typed, and
`network_security_config.xml` blocks it for the whole app. A debug build also trusts certificates added to the device,
so an emulator can use a stand-in receiver.

**Considered options:**

- **`http` for private addresses only.** Android can allow it per host name but not per address range, and the app
  can't know the owner's name in advance. It would have meant opening it for every address.
- **`HttpURLConnection` or an HTTP library.** One POST needs nothing a library adds, and the build pins every
  dependency.

**Trade-offs:** the receiver needs a real certificate, so a bare IP address on the home network won't do. The app can
now reach the network, so a future change could send more than this. From Android 17 an app built for it needs one more
permission (`ACCESS_LOCAL_NETWORK`) to reach a computer on the same local network, though not over a VPN (Android's
docs, checked 22 Dec 2026). The tablet has Android 16. Until the app asks for it, a Send blocked that way goes by the
sync.
