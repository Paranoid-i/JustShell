#!/usr/bin/env python3
# 由用户上传的 Xiaomi 18 Pro 背面+背屏母图制作 1:1 正方形透明屏壳（背屏+Logo 视觉区块居中、底部齐平）：
# 不做机身补全，取母图上部 1208x1251（y=815..2065）；母图模组外框顶边 y≈827、闪光灯底边 y≈1737 的中点 y=1282 映射到 1568x1568 画布正中 784，
# 即左右留白 180、顶部留白 317、底部 0，底部仍与图片齐平。
from PIL import Image
import numpy as np
from scipy import ndimage

SRC = '/home/user/Doubao/chats/38461614552163074/xiaomi_shell_raw/xiaomi18pro_back_source.png'
OUT = '/home/user/Doubao/chats/38461614552163074/padmini-shell/app/src/main/res/drawable-nodpi/shell_xiaomi18pro_back.png'
DBG = '/home/user/Doubao/chats/38461614552163074/work_18back'

orig = np.array(Image.open(SRC).convert('RGB')).astype(np.float32)
H0, W0, _ = orig.shape
assert (W0, H0) == (1208, 2624), (W0, H0)

Y_CROP0 = 815                 # 仅裁掉母图上方纯黑区域，保留 12px 透明顶边
CROP_H = 1251                 # 取母图 y=815..2065；左右 180 + 顶部 317 = 底部齐平的 1568x1568 正方形，背屏模组+闪光灯/LEICA 视觉区块居中
Y_BLOCK_TOP = 827             # 母图机身/背屏模组外框顶边
Y_BLOCK_BOT = 1737            # 母图闪光灯胶囊底边（LEICA 底边约 1705）
top = orig[Y_CROP0:Y_CROP0 + CROP_H, :, :]
th, W0, _ = top.shape
assert (W0, th) == (1208, 1251)
lum = top.max(axis=2)

# 1) alpha：纯黑背景透明，机身保留；边缘一圈暗边做柔化避免换彩色背景后出现黑边/白边
bg_cand = lum < 14
lab, n = ndimage.label(bg_cand)
border_labels = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]])))
border_labels.discard(0)
bg = np.isin(lab, list(border_labels))
alpha = np.where(bg, 0.0, 1.0).astype(np.float32)
inside_dist = ndimage.distance_transform_edt(~bg)
edge = (~bg) & (inside_dist <= 1.0) & (lum < 115)
a_edge = np.clip(lum[edge] / 125.0, 0.12, 1.0)
rgb = top.copy()
rgb[edge] = np.clip(top[edge] / np.maximum(a_edge[:, None], 0.2), 0, 255)
alpha[edge] = a_edge

# 2) 屏幕内显示区：从黑色屏幕环的内孔精确提取
sub = lum[65:755, 120:1090] < 70          # 对应母图 y=880..1569, x=120..1089
lab2, n2 = ndimage.label(sub)
ring_label = lab2[1200 - Y_CROP0 - 65, 142 - 120]
ring = lab2 == ring_label
inner = ndimage.binary_fill_holes(ring) & ~ring
ys, xs = np.where(inner)
SCR_L, SCR_R = 152, 1061
SCR_T, SCR_B = 935 - Y_CROP0, 1530 - Y_CROP0 + 1
assert xs.min() + 120 == SCR_L and xs.max() + 120 == SCR_R - 1
assert ys.min() + 65 == SCR_T and ys.max() + 65 == SCR_B - 1
print('screen rect', SCR_L, SCR_T, SCR_R, SCR_B, 'size', SCR_R - SCR_L, SCR_B - SCR_T)

# 3) 背屏透明孔 + 双摄模组：
# 摄像头圆盘外沿实测在 r≈114.5（115~116 已是屏幕浅灰底），只保留 r<=114.6 的暗色模组，
# 并按圆形 SDF 重做抗锯齿 alpha，避免把周围浅灰屏幕像素带进壳里形成白边/锯齿。
holes = np.zeros((th, W0), dtype=bool)
holes[ys + 65, xs + 120] = True
cx1, cy1 = 300.5, 1084.5 - Y_CROP0
cx2, cy2 = 300.5, 1381.7 - Y_CROP0
CAM_R = 114.6
yy, xx = np.mgrid[0:th, 0:W0]
cam_a = np.zeros((th, W0), dtype=np.float32)
for cx, cy in ((cx1, cy1), (cx2, cy2)):
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    cam_a = np.maximum(cam_a, np.clip(CAM_R + 0.5 - d, 0, 1))
# 孔内：有摄像头覆盖则用其圆形抗锯齿 alpha，其余全部清为透明
alpha[holes] = np.where(cam_a[holes] > 0, cam_a[holes], 0.0)
rgb[holes & (cam_a <= 0)] = 0

out = np.dstack([np.clip(rgb, 0, 255).astype(np.uint8), np.clip(alpha * 255, 0, 255).astype(np.uint8)])
Image.fromarray(out, 'RGBA').save(OUT, optimize=True)
print('saved', OUT, Image.open(OUT).size)

# 4) 调试预览：暗底 / 亮底 / 原屏内容
shell = np.array(Image.open(OUT).convert('RGBA')).astype(np.float32)
M = 180
SHIFT_X = -2          # 水平微调 2px，使背屏中心与画布中心误差 < 0.5px
Wc = W0 + 2 * M
Hc = Wc               # 1:1 正方形
TOP = Hc - th         # 顶部留白 317，底部 0（齐平）

def comp(shot_path, bg):
    if shot_path is None:
        sw, sh = SCR_R - SCR_L, SCR_B - SCR_T
        shot = np.tile(np.linspace(40, 200, sw, dtype=np.float32)[None, :, None], (sh, 1, 3))
        shot[:, :, 1] = np.linspace(90, 230, sh, dtype=np.float32)[:, None]
        shot[:, :, 2] = 210
    else:
        shot = np.array(Image.open(shot_path).convert('RGB').resize((SCR_R - SCR_L, SCR_B - SCR_T))).astype(np.float32)
    canvas = np.zeros((Hc, Wc, 3), dtype=np.float32) + np.array(bg, dtype=np.float32)
    sw, sh = SCR_R - SCR_L, SCR_B - SCR_T
    rad = 86.0
    yy2, xx2 = np.mgrid[0:sh, 0:sw]
    qx = np.maximum(np.abs(xx2 - sw / 2 + 0.5) - (sw / 2 - rad), 0)
    qy = np.maximum(np.abs(yy2 - sh / 2 + 0.5) - (sh / 2 - rad), 0)
    msk = np.clip(rad - np.sqrt(qx * qx + qy * qy) + 0.5, 0, 1)
    x0 = M + SHIFT_X
    area = canvas[TOP + SCR_T:TOP + SCR_B, x0 + SCR_L:x0 + SCR_R]
    area[:] = area * (1 - msk[:, :, None]) + shot * msk[:, :, None]
    a = shell[:, :, 3:4] / 255.0
    reg = canvas[TOP:TOP + th, x0:x0 + W0]
    reg[:] = reg * (1 - a) + shell[:, :, :3] * a
    return Image.fromarray(np.clip(canvas, 0, 255).astype(np.uint8))

orig_shot = DBG + '/screen_orig.png'
Image.open(SRC).crop((152, 935, 1061, 1531)).save(orig_shot)
comp(None, (22, 26, 34)).save(DBG + '/preview_dark.png')
comp(None, (243, 244, 247)).save(DBG + '/preview_light.png')
comp(orig_shot, (243, 244, 247)).save(DBG + '/preview_orig.png')
bc = TOP + ((Y_BLOCK_TOP + Y_BLOCK_BOT) / 2.0 - Y_CROP0)
print('debug previews saved', 'canvas', Wc, Hc, 'screen center', M + SHIFT_X + (SCR_L + SCR_R) / 2, TOP + (SCR_T + SCR_B) / 2, 'visual block center', bc, '(canvas center', Hc / 2.0, ')')
