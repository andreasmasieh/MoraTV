# MoraTV Liquid Glass

An Android library module for drawing a rounded, translucent glass surface over a host-provided
backdrop bitmap. It has no application dependencies and can be consumed by Gradle Android apps.

The host owns backdrop capture and refresh. Pass a blurred scene bitmap to `setBackdrop(bitmap)`,
or pass a `RectF` in bitmap coordinates to sample only the panel's portion of a full-screen
snapshot. The drawable adds a tinted fill, specular sheen, and reflective rim; it falls back to a
solid translucent fill when no backdrop is available.

```java
LiquidGlassDrawable glass = new LiquidGlassDrawable(dpToPx(28));
glass.setBackdrop(blurredScene, new RectF(left, top, right, bottom));
glass.setTintColor(0x40101820);
glass.setRim(0.8f);
glass.setSheen(0.9f);
glass.setEdgeColor(0x40808080);
panel.setBackground(glass);
```

`setBackdrop` retains the bitmap reference. Do not recycle it while the drawable uses it; replace
the bitmap when the host captures a new scene. Apps using the repository's manual `javac` build
can include the Java source directly in their compile inputs.

## License and attribution

This module is distributed under GPL-3.0-only. Its visual treatment is inspired by the Liquid
Glass finish in [SA7ANI/Lumiere-TV](https://github.com/SA7ANI/Lumiere-TV), which is also
GPL-3.0-only. The module has an independent drawable API and does not depend on Lumiere TV's
application classes.
