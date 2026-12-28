#!/usr/bin/env python3
"""Turns the published TinyCLIP model into the three files PicSift ships.

    pip install torch transformers litert-torch ai-edge-quantizer
    python3 tools/models/convert_tinyclip.py <folder with the downloaded model> app/src/main/assets/models

The model is wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M on Hugging Face (MIT licence). The weights are
stored in 8 bits, which makes the files a quarter of the size and changes the answers very little.
Normalising the colours is part of the picture model, so the app only has to hand over 0..1 values.

face_detector.tflite and face_landmarks.tflite next to them are not made here: they are the files
face_detector.tflite and face_landmarks_detector.tflite inside Google's face_landmarker.task
(Apache 2.0), unchanged:
https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/latest/face_landmarker.task
"""
import json
import sys
from pathlib import Path

import torch
import litert_torch
from ai_edge_quantizer import quantizer, recipe
from transformers import CLIPModel

SOURCE, OUT = Path(sys.argv[1]), Path(sys.argv[2])
MEAN, STD = (0.48145466, 0.4578275, 0.40821073), (0.26862954, 0.26130258, 0.27577711)


class Picture(torch.nn.Module):
    def __init__(self, clip):
        super().__init__()
        self.vision, self.project = clip.vision_model, clip.visual_projection
        self.register_buffer("mean", torch.tensor(MEAN).view(1, 3, 1, 1))
        self.register_buffer("std", torch.tensor(STD).view(1, 3, 1, 1))

    def forward(self, rgb):  # 1 x 224 x 224 x 3, 0..1
        x = (rgb.permute(0, 3, 1, 2) - self.mean) / self.std
        return self.project(self.vision(pixel_values=x).pooler_output)


class Words(torch.nn.Module):
    """Runs one phrase. The caller says where the phrase ends, because that position is the answer."""

    def __init__(self, clip):
        super().__init__()
        t = clip.text_model
        self.embeddings, self.encoder, self.norm = t.embeddings, t.encoder, t.final_layer_norm
        self.project = clip.text_projection
        n = clip.config.text_config.max_position_embeddings
        self.register_buffer("causal", torch.full((n, n), -1e4).triu(1).view(1, 1, n, n))

    def forward(self, ids, last):  # ids: 1 x 77 int, last: 1 x 77 with a one at the end of the phrase
        x = self.embeddings(input_ids=ids)
        for layer in self.encoder.layers:
            x = layer(x, attention_mask=self.causal)
            x = x[0] if isinstance(x, tuple) else x
        return self.project((self.norm(x) * last.unsqueeze(-1)).sum(1))


def write(module, sample, name):
    raw = OUT / f"{name}_float.tflite"
    litert_torch.convert(module.eval(), sample).export(str(raw))
    q = quantizer.Quantizer(str(raw))
    q.load_quantization_recipe(recipe.dynamic_wi8_afp32())
    target = OUT / f"{name}.tflite"
    q.quantize().export_model(str(target), overwrite=True)
    raw.unlink()
    print(target, target.stat().st_size)


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    clip = CLIPModel.from_pretrained(SOURCE, attn_implementation="eager").eval()
    n = clip.config.text_config.max_position_embeddings
    write(Picture(clip), (torch.rand(1, 224, 224, 3),), "tinyclip_picture")
    ids = torch.zeros(1, n, dtype=torch.int32)
    write(Words(clip), (ids, torch.zeros(1, n)), "tinyclip_words")

    # The word list can be rebuilt from the merges, so those are all the app needs.
    merges = json.loads((SOURCE / "tokenizer.json").read_text())["model"]["merges"]
    lines = [m if isinstance(m, str) else " ".join(m) for m in merges]
    (OUT / "tinyclip_merges.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
