# Stand-in emulator (test only, never shipped)

A 2 MB app that registers the same intent filter Dolphin's Android builds do
(`ACTION_VIEW` + `application/octet-stream`) and then does what an emulator must: **read the disc
out of the `content://` URI it was handed**, printing the GameCube magic bytes.

It exists because a hand-off can look successful while being useless. If the launcher forgets
`FLAG_GRANT_READ_URI_PERMISSION`, the emulator still starts, still shows the disc name, and still
fails the moment it tries to open the file. `tools/handoff-check.sh` drives this app and fails the
gate on exactly that.

Run it with:

```bash
./tools/handoff-check.sh
```

Expected output:

```
ok: launcher started the emulator with an explicit package
ok: intent carried the disc URI and the octet-stream type
ok: emulator read the disc through the granted content:// URI (game id GC6E)
```

It is deliberately outside the app's Gradle build (`app/` module here is its own project) and is
never packaged into `dev.stonedmodder.colosseum`.
