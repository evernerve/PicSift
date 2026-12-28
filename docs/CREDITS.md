# Type and icons in the app

| What | Source | Licence |
|---|---|---|
| Inter, with a reduced character set | [rsms/inter](https://github.com/rsms/inter) | [SIL Open Font License 1.1](licences/inter-ofl.txt) |
| Icon outlines | [Lucide](https://github.com/lucide-icons/lucide) | [ISC, parts MIT](licences/lucide-isc.txt) |

# Models in the app

| What | Source | Licence |
|---|---|---|
| TinyCLIP ViT-8M/16 Text-3M, trained on YFCC15M, stored in 8 bits | [wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M](https://huggingface.co/wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M) | [MIT](licences/tinyclip-mit.txt) |
| Face detector and face landmarks | [MediaPipe Face Landmarker](https://ai.google.dev/edge/mediapipe/solutions/vision/face_landmarker) | [Apache 2.0](licences/apache-2.0.txt) |
| LiteRT, which runs them | [google-ai-edge/LiteRT](https://github.com/google-ai-edge/LiteRT) | [Apache 2.0](licences/apache-2.0.txt) |

[`tools/models/convert_tinyclip.py`](../tools/models/convert_tinyclip.py) makes the TinyCLIP files.

# Sample media in the demos

The screenshots and recordings show a gallery built by
[`tools/demo/make_sample_gallery.py`](../tools/demo/make_sample_gallery.py). The landscapes and clips
are drawn by that script. The photographs are sample data from two Python libraries:

| Photo | Source | Licence |
|---|---|---|
| Coffee cup, cat, rocket | [scikit-image sample data](https://scikit-image.org/docs/stable/api/skimage.data.html) | Public domain / CC0 |
| Portrait of an astronaut (only in the device tests) | NASA, via scikit-image | Public domain |
| Temple (`china.jpg`) | [danielbuechele on Flickr](https://www.flickr.com/photos/danielbuechele/6061409035/), via scikit-learn | [CC BY 2.0](https://creativecommons.org/licenses/by/2.0/) |
| Flower (`flower.jpg`) | [vultilion on Flickr](https://www.flickr.com/photos/vultilion/6056698931/), via scikit-learn | [CC BY 2.0](https://creativecommons.org/licenses/by/2.0/) |
