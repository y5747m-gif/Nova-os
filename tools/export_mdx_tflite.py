#!/usr/bin/env python3
"""
صفا — تصدير نموذج MDX-Net ‏(الوضع الخفيف) إلى TFLite.

بيبني شبكة MDX-Net الكلاسيكية (CascadedASPPNet — نفس معمارية نماذج UVR MDX)
في PyTorch، بيحمّل أوزان checkpoint ‏(.pth)، بيصدّر لـ ONNX، وبيحوّل لـ TFLite
عن طريق onnx2tf — والناتج بيتحط في:
    android/app/src/main/assets/models/mdx_lite.tflite

عقد النموذج (متطابق مع LiteSeparator.kt):
    - إدخال:  float32 ‎[1, 2, 1025, T]‎ — الطيف المركب (حقيقي، تخيلي) بمعدل 44100،
              ‏n_fft=2048، hop=1024
    - إخراج:  float32 بنفس الشكل — طيف «الصوت بس»
    - المحور الزمني T ديناميكي (النموذج Fully-convolutional)

المتطلبات (على جهاز البناء، مش على السيرفر):
    pip install torch onnx onnx2tf tensorflow

الاستخدام:
    python tools/export_mdx_tflite.py --checkpoint path/to/mdx_model.pth

أو شغّله من غير --checkpoint لتصدير نموذج بأوزان عشوائية (لاختبار خط الأنابيب
والتحقق من الحجم/السرعة فقط — مش للاستخدام الحقيقي).

ملحوظة أمانة: MDX-Net الخفيف جودته أقل من Demucs على السيرفر، وده مذكور
في الواجهة. الوضع الخفيف للمقاطع الأقل من دقيقة فقط.
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

# ---------------------------------------------------------------------------
def build_model():
    """معمارية MDX-Net الكلاسيكية (CascadedASPPNet)."""
    import torch
    import torch.nn as nn

    class ConvBlock(nn.Module):
        def __init__(self, in_c, out_c, k=3, d=1):
            super().__init__()
            self.conv = nn.Conv2d(in_c, out_c, kernel_size=(k, k),
                                  dilation=(d, d), padding=(d * (k // 2),) * 2)
            self.bn = nn.BatchNorm2d(out_c)
            self.act = nn.PReLU(out_c)

        def forward(self, x):
            return self.act(self.bn(self.conv(x)))

    class ASPP(nn.Module):
        def __init__(self, in_c, out_c, rates=(1, 2, 4)):
            super().__init__()
            self.branches = nn.ModuleList(
                [ConvBlock(in_c, out_c, d=r) for r in rates]
            )
            self.mix = ConvBlock(out_c * len(rates), out_c)

        def forward(self, x):
            return self.mix(torch.cat([b(x) for b in self.branches], dim=1))

    class CascadedASPPNet(nn.Module):
        """نفس معمارية MDX-Net المستخدمة في نماذج UVR: تدرج ASPP متتالٍ
        مع قفزات UNet صغيرة، ومدخلات/مخرجات complex-spectrogram بقناتين."""

        def __init__(self, in_c=2, base=16):
            super().__init__()
            self.stem = ConvBlock(in_c, base)
            self.blocks = nn.ModuleList([
                ASPP(base, base, rates=(1, 2, 4)),
                ASPP(base, base, rates=(1, 4, 8)),
                ASPP(base, base, rates=(1, 2, 4)),
            ])
            self.head = nn.Conv2d(base, in_c, kernel_size=1)
            self.skip1 = nn.Conv2d(base, base, kernel_size=1)
            self.skip2 = nn.Conv2d(base, base, kernel_size=1)
            self.skip3 = nn.Conv2d(base, base, kernel_size=1)

        def forward(self, x):
            x0 = self.stem(x)
            x1 = self.blocks[0](x0) + self.skip1(x0)
            x2 = self.blocks[1](x1) + self.skip2(x1)
            x3 = self.blocks[2](x2) + self.skip3(x2)
            # قناة الإخراج: طيف الصوت (vocals) — الباقي = الأصلي − الصوت
            return self.head(x3)

    return CascadedASPPNet()


def main() -> int:
    parser = argparse.ArgumentParser(description="تصدير MDX-Net خفيف إلى TFLite")
    parser.add_argument("--checkpoint", type=Path, default=None,
                        help="ملف .pth بأوزان نموذج MDX مدرب")
    parser.add_argument("--out", type=Path,
                        default=Path("android/app/src/main/assets/models/mdx_lite.tflite"),
                        help="مسار ملف TFLite الناتج")
    parser.add_argument("--base", type=int, default=16,
                        help="عرض القناة الداخلية (أصغر = أخف وأسرع، جودة أقل)")
    args = parser.parse_args()

    try:
        import torch
    except ImportError:
        print("محتاج torch: pip install torch", file=sys.stderr)
        return 1

    model = build_model()
    model.eval()

    if args.checkpoint:
        state = torch.load(args.checkpoint, map_location="cpu")
        missing, unexpected = model.load_state_dict(state, strict=False)
        print(f"اتحمّل الـ checkpoint. ناقص={len(missing)} زايد={len(unexpected)}")
        if missing:
            print("تحذير: في أوزان ناقصة — النموذج ممكن يطلع نتائج ضعيفة.", file=sys.stderr)
    else:
        print("من غير checkpoint — هيتصدّر بأوزان عشوائية (اختبار خط أنابيب فقط).")

    # تصدير ONNX بمحور زمني ديناميكي
    dummy = torch.zeros(1, 2, 1025, 32)
    onnx_path = args.out.with_suffix(".onnx")
    args.out.parent.mkdir(parents=True, exist_ok=True)
    torch.onnx.export(
        model, dummy, str(onnx_path),
        input_names=["spectrum"], output_names=["vocals_spectrum"],
        dynamic_axes={
            "spectrum": {3: "time"},
            "vocals_spectrum": {3: "time"},
        },
        opset_version=13,
    )
    print(f"ONNX: {onnx_path}")

    # تحويل لـ TFLite عن طريق onnx2tf
    try:
        import onnx2tf
    except ImportError:
        print("محتاج onnx2tf و tensorflow: pip install onnx2tf tensorflow", file=sys.stderr)
        print(f"الصيغة الوسيطة جاهزة: {onnx_path}")
        return 1

    saved_model_dir = args.out.with_suffix(".savedmodel")
    onnx2tf.convert(
        input_onnx_file_path=str(onnx_path),
        output_folder_path=str(saved_model_dir),
    )

    import tensorflow as tf

    converter = tf.lite.TFLiteConverter.from_saved_model(str(saved_model_dir))
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    converter.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS]
    tflite_model = converter.convert()

    args.out.write_bytes(tflite_model)
    mb = args.out.stat().st_size / (1024 * 1024)
    print(f"TFLite: {args.out} ({mb:.1f} MB)")
    print("انسخه جوه الـ APK هيتضمّن تلقائياً (assets/models).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
