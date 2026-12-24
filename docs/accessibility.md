# Accessibility

You get most of this with no extra code:

- **Summary**: each plot has a text with its type, axis ranges, extremes and last values. A screen reader reads it in Compose and in an SVG.
- **Keyboard**: in Compose, the arrow keys move between points, and each point is read out. In a `Figure`, the up and down arrows also step to the next panel.
- **Shapes and dashes**: use `shapeBy` next to `colorBy`, so a reader who cannot tell two colors apart still can tell the series apart.
- **Reduced motion**: when the system asks for less motion, plots change without animation.

## Sound

`kiteplot-compose-sound` plays a plot as tones. A high value has a high pitch, and time runs from left to right. It starts with the S key or the screen reader action "Play sound". Nothing plays by itself.

Short extra sounds mark the lowest and the highest value, a gap, and the place where a series crosses zero. Lines of different categories play one after another, each with its own timbre.
