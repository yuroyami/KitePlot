# Module kiteplot-compose-sound

Plays KitePlot plots as sound, for people who do not see them. A high value is a high tone, and time runs along the x axis.

```kotlin
PlotSounds {
    Plot(spec, Modifier.fillMaxWidth().height(240.dp))
}
```

- The S key plays the plot with keyboard focus, or stops it. Screen readers get the action "Play sound".
- Each mark that the arrow keys reach plays one tone.
- Nothing plays on its own. `muted` turns all of it off.

The tones come from the module `kiteplot-sonify`. They go to the speakers through KiteAudio, the audio library of the same family.

# Package io.github.yuroyami.kiteplot.compose.sound

`PlotSounds`, which gives the plots inside it a sound.
