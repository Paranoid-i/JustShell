#!/usr/bin/env python3
# 由用户上传的 Xiaomi 18 Pro 背面+背屏母图制作透明屏壳（保留原像素，补全被裁掉的机身后半段）
from PIL import Image
import numpy as np
from scipy import ndimage
import os

SRC = '/home/user/Doubao/chats/38461614552163074/xiaomi_shell_raw/xiaomi18pro_back_source.png'
OUT = '/home/user/Doubao/chats/38461614552163074/padmini-shell/app/src/main/res/drawable-nodpi/shell_xiaomi18pro_back.png'
DBG = '/home/user/Doubao/chats/38461614552163074/work_18back'

orig = np.array(Image.open(SRC).convert('RGB')).astype(np.float32)
H0, W0, _ = orig.shape
assert (W0, H0) == (1208, 2624), (W0, H0)

Y_CROP0 = 815                 # 母图上移裁掉纯黑上方留白，只保留 12px 透明顶边
TOP_MARGIN = 12
PHONE_TOP = 12
PHONE_H = 2340                # 1126 x 2340 ≈ 2.078，与 Xiaomi 18 Pro 正面模板比例一致
BOTTOM = PHONE_TOP + PHONE_H - 1
CANVAS_H = BOTTOM + 1 + TOP_MARGIN  # 2364

top = orig[Y_CROP0:, :, :]    # 1809 行
th = top.shape[0]
lum = top.max(axis=2)

# 1) 母图上半段 alpha：黑色背景为透明，机身为不透明（背景是纯黑且与机身由亮银中框分隔）
bg_cand = lum < 14
lab, n = ndimage.label(bg_cand)
border_labels = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]])))
border_labels.discard(0)
bg = np.isin(lab, list(border_labels))
alpha_top = np.where(bg, 0.0, 1.0).astype(np.float32)
# 边缘抗锯齿细化：紧贴透明背景的一圈暗边按亮度给半透明，避免换彩色背景后出现黑边
inside_dist = ndimage.distance_transform_edt(~bg)
edge = (~bg) & (inside_dist <= 1.0) & (lum < 115)
a_edge = np.clip(lum[edge] / 125.0, 0.12, 1.0)
rgb_top = top.copy()
rgb_top[edge] = np.clip(top[edge] / np.maximum(a_edge[:, None], 0.2), 0, 255)
alpha_top[edge] = a_edge

# 2) 屏幕内显示区：从黑色屏幕环的内孔精确提取
sub = top[65:755, 120:1090].max(axis=2) < 70      # 对应母图 y=880..1569, x=120..1089
lab2, n2 = ndimage.label(sub)
ring_label = lab2[1200 - Y_CROP0 - 65, 142 - 120]
ring = lab2 == ring_label
inner = ndimage.binary_fill_holes(ring) & ~ring
ys, xs = np.where(inner)
SCR_L, SCR_R = 152, 1061
SCR_T, SCR_B = 935 - Y_CROP0, 1530 - Y_CROP0 + 1
assert xs.min() + 120 == SCR_L and xs.max() + 120 == SCR_R - 1, (xs.min(), xs.max())
assert ys.min() + 65 == SCR_T and ys.max() + 65 == SCR_B - 1, (ys.min(), ys.max())
print('screen rect', SCR_L, SCR_T, SCR_R, SCR_B, 'size', SCR_R - SCR_L, SCR_B - SCR_T)

# 3) 拼出完整机身 alpha：可见段用母图；下半段直边沿用机身中段轮廓；底部圆角垂直镜像顶部圆角轮廓
alpha = np.zeros((CANVAS_H, W0), dtype=np.float32)
alpha[:th] = alpha_top
straight = alpha_top[1700] > 0.5
row_mirror_ref = (PHONE_TOP + BOTTOM)
for y in range(th, BOTTOM + 1):
    ym = row_mirror_ref - y
    if 0 <= ym < 300:
        alpha[y] = alpha_top[ym]
    else:
        alpha[y] = straight.astype(np.float32)

# 4) 机身颜色：可见段保留原像素；下延段用母图最后一行的横向材质（高斯平滑）延续，底部圆角补银框边缘明暗
rgb = np.zeros((CANVAS_H, W0, 3), dtype=np.float32)
rgb[:th] = rgb_top
last_profile = orig[2612:2624].mean(axis=0)
profile = ndimage.gaussian_filter1d(last_profile, sigma=1.2, axis=0)
# 下半段用母图最后 240 行做无接缝镜像延续（保留磨砂纹理与纵向明暗），避免出现横向拼接缝
for i, y in enumerate(range(th, BOTTOM + 1)):
    off = i % 480
    k = off if off < 240 else 480 - off
    rgb[y] = top[th - 1 - k]
# 底部银框 rim：按到透明边缘的距离做 140→235 的银框明暗过渡
dist = ndimage.distance_transform_edt(alpha > 0.5)
rim_pts = np.array([0, 2, 6, 12, 18, 27], dtype=np.float32)
rim_val = np.array([138, 152, 172, 202, 230, 246], dtype=np.float32)
base_lum = profile.mean(axis=1)
rim_lum = np.interp(dist, rim_pts, rim_val).astype(np.float32)
rim_lum = np.where(dist >= 27, base_lum[None, :], rim_lum)
w_rim = np.clip((27.0 - dist) / 27.0, 0, 1)
w_rim = (w_rim ** 1.35) * 0.92
rim_rgb = np.repeat(rim_lum[:, :, None], 3, axis=2)
ext = (np.arange(CANVAS_H) >= th)[:, None]
rgb = np.where(ext[:, :, None], rgb * (1 - w_rim[:, :, None]) + rim_rgb * w_rim[:, :, None], rgb)

# 5) 背屏透明孔：内显示区透明，但保留两颗置于屏幕上的圆形摄像头模组（含抗锯齿边缘）
cx1, cy1 = 300.5, 1084.5 - Y_CROP0
cx2, cy2 = 300.5, 1381.7 - Y_CROP0
CAM_R = 116.4
yy, xx = np.mgrid[0:th, 0:W0]
holes = np.zeros((th, W0), dtype=bool)
holes[ys + 65, xs + 120] = True
cam_alpha = np.zeros((th, W0), dtype=np.float32)
for cx, cy in ((cx1, cy1), (cx2, cy2)):
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    cam_alpha = np.maximum(cam_alpha, np.clip(CAM_R + 0.5 - d, 0, 1))
# 只清除屏幕内孔中的像素；摄像头及其 AA 边缘恢复原像素与 alpha
clear = holes & (cam_alpha <= 0.001)
alpha[:th][clear] = 0.0
# 摄像头边缘：壳层 alpha 与原始细节混合，边缘外圈轻微内收 0.4px 形成干净抗锯齿
for cx, cy in ((cx1, cy1), (cx2, cy2)):
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
    ring_cam = (d <= CAM_R + 1.2) & (d >= CAM_R - 1.2) & holes
    # 圆内/边缘保持母图像素，alpha 用圆形 SDF AA
    a = np.clip(CAM_R + 0.5 - d, 0, 1)
    sel = (d <= CAM_R + 0.5) & holes
    alpha[:th][sel] = np.maximum(alpha[:th][sel], a[sel])

# 清理屏幕孔内残留在孔中心外圈 1px 的抗锯齿灰边（内孔边界 AA 用 alpha 保留原环像素）
out = np.dstack([np.clip(rgb, 0, 255).astype(np.uint8), np.clip(alpha * 255, 0, 255).astype(np.uint8)])
Image.fromarray(out, 'RGBA').save(OUT, optimize=True)
print('saved', OUT, Image.open(OUT).size)

# 6) 调试：用原图屏幕内容 + 渐变测试铺到孔里，输出暗/亮底预览
shell = np.array(Image.open(OUT).convert('RGBA')).astype(np.float32)
M = 180
def comp(shot_path, bg):
    if shot_path is None:
        sw, sh = SCR_R - SCR_L, SCR_B - SCR_T
        shot = np.tile(np.linspace(40, 200, sw, dtype=np.float32)[None, :, None], (sh, 1, 3))
        shot[:, :, 1] = np.linspace(90, 230, sh, dtype=np.float32)[:, None]
        shot[:, :, 2] = 210
    else:
        shot = np.array(Image.open(shot_path).convert('RGB').resize((SCR_R - SCR_L, SCR_B - SCR_T))).astype(np.float32)
    Wc = W0 + 2 * M
    Hc = CANVAS_H + 2 * M
    canvas = np.zeros((Hc, Wc, 3), dtype=np.float32) + np.array(bg, dtype=np.float32)
    # 先放截图（带圆角蒙版）
    sw, sh = SCR_R - SCR_L, SCR_B - SCR_T
    rad = 86.0
    yy2, xx2 = np.mgrid[0:sh, 0:sw]
    # 圆角矩形 SDF
    qx = np.maximum(np.abs(xx2 - sw / 2 + 0.5) - (sw / 2 - rad), 0)
    qy = np.maximum(np.abs(yy2 - sh / 2 + 0.5) - (sh / 2 - rad), 0)
    msk = np.clip(rad - np.sqrt(qx * qx + qy * qy) + 0.5, 0, 1)
    area = canvas[M + SCR_T:M + SCR_B, M + SCR_L:M + SCR_R]
    area[:] = area * (1 - msk[:, :, None]) + shot * msk[:, :, None]
    # 再叠壳
    a = shell[:, :, 3:4] / 255.0
    reg = canvas[M:M + CANVAS_H, M:M + W0]
    reg[:] = reg * (1 - a) + shell[:, :, :3] * a
    return Image.fromarray(np.clip(canvas, 0, 255).astype(np.uint8))

orig_shot = '/home/user/Doubao/chats/38461614552163074/work_18back/screen_orig.png'
Image.open(SRC).crop((152, 935, 1061, 1531)).save(orig_shot)
comp(None, (22, 26, 34)).save(DBG + '/preview_dark.png')
comp(None, (243, 244, 247)).save(DBG + '/preview_light.png')
comp(orig_shot, (243, 244, 247)).save(DBG + '/preview_orig.png')
print('debug previews saved')
