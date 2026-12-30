"""Puts the pictures of `runClientShow` together: film.py <folder with one folder a scene> <folder for the clips>"""
import bisect, pathlib, subprocess, sys

FPS, TICKS = 30, 20
source, target = map(pathlib.Path, sys.argv[1:3])
target.mkdir(parents=True, exist_ok=True)
for scene in sorted(p for p in source.iterdir() if p.is_dir()):
    pictures = sorted(scene.glob("*.png"))
    times = [int(p.stem) / 1000 for p in pictures]
    if len(times) < 2: continue
    wide = max(b - a for a, b in zip(times, times[1:]))
    print(f"{scene.name}: {len(times)} pictures for {times[-1] - times[0]:.0f} ticks, widest gap {wide:.2f} ticks")
    for name, speed in ((scene.name, 1.0), (scene.name + "-slow", 0.4)):
        step = TICKS * speed / FPS
        chosen = []
        at = times[0]
        while at <= times[-1]:
            i = bisect.bisect_left(times, at)
            if i > 0 and (i == len(times) or at - times[i - 1] < times[i] - at): i -= 1
            chosen.append(pictures[i])
            at += step
        listing = target / (name + ".txt")
        listing.write_text("".join(f"file '{p.resolve()}'\nduration {1 / FPS:.6f}\n" for p in chosen))
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", str(listing), "-vf", "crop=trunc(iw/2)*2:trunc(ih/2)*2",
                        "-r", str(FPS), "-c:v", "libx264", "-crf", "20", "-pix_fmt", "yuv420p", "-movflags", "+faststart", str(target / (name + ".mp4"))], check=True)
        listing.unlink()
