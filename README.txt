NPRO Chinese-Khmer Dub v3.3 ANDROID FULL STANDALONE - NO PC (UPDATER FIX)
Install APK over v3.2 (same key, data/script/model/voice cache/layers kept).
Header: v3.3 ANDROID FULL.

v3.3 UPDATER FIX: every check reads BOTH version.json AND GitHub Releases
latest and picks the highest versionCode/tag (stale version.json v3.0 no
longer hides Release v3.2+). Launch auto-check max every 10 min (was 6h),
CHECK UPDATE NOW always realtime. Log diagnostic: installed / version.json /
releases / chosen. Popup shows installed -> latest + source. Skip/Later
cleared when a newer version appears. Current version read from the real
installed package, never a stale constant.

AUTO performance (default): probes duration/size/resolution/RAM/thermal/battery.
Small = Balanced 1080p, medium = 900p, long/large = 720p, huge/low-RAM =
540p low-memory. Manual Smooth/Balanced/Quality still available.
Workers adapt x1-x2 (never turbo against translate/voice providers), ASR
threads/chunk adapt, cache caps adapt.

Streaming everywhere: original audio decode -> ring buffer -> 186ms mix blocks
-> AAC; voice WAVs read by block; video decode/GL/encode frame by frame;
save copies in 1MB blocks with size verify. No whole video/audio in RAM.
Checkpoints: ASR listen resume, translate partial, voice cache, render
audio/video stage. Cancel keeps checkpoints, deletes partial temp only.
Preflight: temp-space estimate vs free disk, thermal/battery guard dialog,
elapsed + ETA progress, thumbnail cache, LRU cache prune.

Kept: live preview direct edit (preview=export), done sound at 100%,
natural Edge Piseth/Sreymom + labelled Google fallback, realtime in-app
update popup + direct download/install. SFX = original ducked 12% (not Demucs).
Voice + translate need internet; ASR model 25MB downloads once (resumable),
then listening offline.
