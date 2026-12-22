# Vela’s miniature studio

The editor uses 13 transparent WebP renders of original Blender models. Their combined size is 188,990 bytes. They live in [drawable-nodpi](../../app/src/main/res/drawable-nodpi) and work offline.

- [Studio tools](studio_tools.py) builds the wand, scissors, frame, gauge, palette and sun.
- [Book cat](studio_cat.py) builds the sleeping tabby, its markings, collar and books.
- [Garden](studio_garden.py) builds the potted sprout, toadstools, trees, branch, lamp and clock.

The library card in [Garden.kt](../../app/src/main/java/app/vela/wallpaper/ui/Garden.kt) places the renders at different depths. A horizontal touch changes its perspective and shifts the layers by different amounts. The sun and crescent, glow, hills and glints are drawn in Compose. A separate clock runs the decorative scene at up to 24 updates per second. The finger response uses spring animation. Turning off interface animations or entering Battery Saver disables ambient movement.

## Rebuild the art

The renders are checked in. No Blender installation is needed to build the APK. To regenerate the images, use a separate Python 3.11 environment with the Blender Python module. From the project root run the following commands.

```sh
python -m pip install bpy==4.3.0 numpy==1.26.4 Pillow==13.0.0
python tools/artwork/studio_garden.py
python tools/artwork/studio_cat.py
python tools/artwork/studio_tools.py
```

The scripts generate and light the meshes, render them with Cycles and write the resources directly. The editor uses ordinary Android drawing layers so the live wallpaper has no extra 3D scene to render.
