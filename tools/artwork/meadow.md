# Meadow

The [original background painting](meadow-source.png) was generated with the built-in OpenAI image generation tool. The [renderer](meadow.py) keeps the background stationary. It draws swallows, drifting leaves, seeds, pollen and chimney smoke on separate layers at 24 frames per second. The loop lasts eight seconds.

## Project assets

- [Live wallpaper](../../app/src/main/res/raw/meadow.mp4)
- [Preview and Android picker poster](../../app/src/main/res/drawable-nodpi/meadow.webp)

The app ships with both assets and runs offline. To regenerate them, install Python 3.9+, NumPy, Pillow and FFmpeg with libx264. From the repository root, run `python tools/artwork/meadow.py`. Use `python tools/artwork/meadow.py preview.png` for a still preview.

## Image generation prompt

Create an ORIGINAL full-bleed vertical 9:16 hand-painted animated-film background illustration for a cozy live wallpaper. Pure picture only, absolutely no text, typography, app UI, borders or logos. Studio Ghibli-inspired Japanese pastoral background art, traditional gouache over watercolor, finely observed painterly detail, luminous summer afternoon light, romantic and serene, deep cool blue-green shadows against dazzling tender fresh yellow greens. Beautiful layered depth with a crisp silhouette readable even small. Centerpiece: a magical but believable, very inviting small mossy woodland cottage, cream stucco, dark timber, terracotta reddish-orange tiled gabled roof, stone chimney with NO smoke, climbing greenery and little amber lit windows amidst lush bushes and flowering vines. The cottage occupies about 38 percent of image width CENTERED at x 50%, y 48%, roof peak at 37%, front door at 55%. A narrow curving sunlit sandy footpath winds from it down through a vivid fresh grassy meadow on a hillside dotted with gold buttercups, little white daisies and a few coral poppies. Deep forest green framing foliage and overhanging boughs of a big leafy tree on the LEFT, a rustic wood fence beside the path on the right, alternating pools of glowing sunshine and dappled shade. In the distance on the right, layered misty blue-green rolling mountains and a sliver of valley. The upper third is a breezy, saturated turquoise-blue summer sky with huge billowing cream sunlit cumulus clouds. The bottom quarter falls away into deeper, cooler shaded foreground meadow grasses. Lovely sense of air and space. Keep the cottage, green meadow and open sky visible together if the viewer crops to the central square. Painterly, exquisite, emotionally warm, not 3D or photography, no neon, no sepia wash, no people or characters or animals, no movie-specific scene or buildings. Vertical composition.
