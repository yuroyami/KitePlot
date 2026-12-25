# Module kiteplot-sonify

Turns a plot into sound, so people who do not see it can hear its shape. A high value is a high tone, and time runs along the x axis.

```kotlin
val sound = sonify(frame)
val samples = sound.render(sampleRate = 48_000)
```

- `sonify` makes the tones from a `PlotFrame`, or from numbers of your own.
- Series play one after another, each with its own timbre. The tones move from the left ear to the right ear.
- Short cues mark the lowest and the highest value, a change of sign, and a gap in the data.
- `PlotSound.render` gives stereo samples for an audio library. This module opens no audio device and plays nothing.

# Package io.github.yuroyami.kiteplot.sonify

`sonify`, and `PlotSound` with the tones and samples.
