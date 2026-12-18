"""生成模拟 IHC 明场切片图，用于验证组化工具链路。
结构：淡粉紫背景 + 苏木素浅蓝核 + DAB 棕色阳性斑块
三组阳性程度：对照 < 治疗 < 模型
"""
import os, random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 1920, 986
random.seed(7)
np.random.seed(7)

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '_test_ihc')
GROUPS = [('1.正常', 0.012, 0.35), ('2.模型', 0.075, 1.0), ('3.治疗', 0.038, 0.62)]


def make(group, cover, strength, idx):
    # 背景：组织铺满视野，淡粉紫
    base = np.zeros((H, W, 3), np.float32)
    base[:, :] = (236, 226, 228)

    img = Image.fromarray(base.astype(np.uint8))
    d = ImageDraw.Draw(img, 'RGBA')

    # 浅蓝苏木素核（点状）
    for _ in range(1400):
        x, y = random.uniform(0, W), random.uniform(0, H)
        r = random.uniform(4, 9)
        d.ellipse([x - r, y - r, x + r, y + r], fill=(150, 160, 200, 70))

    # 组织纹理：淡色不规则块，模拟腺体/间质
    for _ in range(90):
        x, y = random.uniform(0, W), random.uniform(0, H)
        rw, rh = random.uniform(40, 130), random.uniform(30, 90)
        d.ellipse([x - rw, y - rh, x + rw, y + rh], fill=(225, 213, 218, 45))

    img = img.filter(ImageFilter.GaussianBlur(1.2))
    d = ImageDraw.Draw(img, 'RGBA')

    # DAB 棕色阳性：面积按 cover 控制
    n_blob = 220
    blob_area_ratio = cover / n_blob
    side = int((blob_area_ratio * W * H) ** 0.5)
    for _ in range(n_blob):
        x, y = random.uniform(0, W), random.uniform(0, H)
        rw = side * random.uniform(0.5, 1.4)
        rh = side * random.uniform(0.5, 1.4)
        v = int(255 - (255 - 90) * strength * random.uniform(0.55, 1.0))
        # 棕色：R > G > B，蓝通道最低
        col = (int(v * 1.22), int(v * 0.92), int(v * 0.62), random.randint(120, 215))
        d.ellipse([x - rw, y - rh, x + rw, y + rh], fill=col)

    img = img.filter(ImageFilter.GaussianBlur(0.7))
    arr = np.array(img).astype(np.int16)
    arr += np.random.normal(0, 3.0, arr.shape).astype(np.int16)
    arr = np.clip(arr, 0, 255).astype(np.uint8)

    folder = os.path.join(OUT, group)
    os.makedirs(folder, exist_ok=True)
    p = os.path.join(folder, f'{group[0]}-{idx}-200.jpg')
    Image.fromarray(arr).save(p, quality=93)
    blue = arr[:, :, 2]
    print(f'{p}  blue mean={blue.mean():.1f} min={blue.min()}')


for g, cover, st in GROUPS:
    for i in range(1, 4):
        make(g, cover * random.uniform(0.85, 1.15), st * random.uniform(0.9, 1.08), i)
print('done')
