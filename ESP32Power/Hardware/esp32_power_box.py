# -*- coding: utf-8 -*-
"""
ESP32 继电器驱动盒 — Fusion 360 脚本（API 脚本）

用法：
1. 把本文件与 esp32_power_box.manifest 放到同一目录，例如：
   %APPDATA%\Autodesk\Autodesk Fusion 360\API\Scripts\ESP32_Power_Box\
2. 打开 Fusion 360，点击 工具 → 附加模块 → Scripts 标签，
   选中 ESP32_Power_Box → Run
3. 生成：可拆卸盖子的外壳（ESP32 腔 + 驱动板腔 + USB 口 + 两根触点线孔）

注意：尺寸是按常见 ESP32-DevKit 与 6x8cm 洞洞板裁切后预估的，
如你手中开发板不是 DevKit 尺寸，请修改文件顶部的 BOX_ESP / BOX_DRV
数组，再重新 Run。
"""

import adsk.core
import adsk.fusion
import traceback
import math

# ===================== 尺寸参数（mm，可按实物修改） =====================
WALL = 2.0            # 壁厚
LID_GAP = 0.3         # 盖子与盒体间隙，盖子可拆卸
POST_H = 4.0          # 内部支柱高度
POST_DIA = 3.0        # 支柱直径（M3 螺丝柱）

# ESP32 开发板安装腔（按常见 ESP32-DevKit 约 57x27x12 mm 预留，边缘留余量）
BOX_ESP = [64.0, 36.0, 16.0]      # 长 x 宽 x 高
# 驱动板安装腔（洞洞板裁剪后预留 44x36x12，边缘留余量）
BOX_DRV = [48.0, 40.0, 16.0]

# USB 面板口孔（按 Micro-USB / USB-C 面板母座通用预留）
USB_HOLE = [9.0, 5.0]             # 宽 x 高

# 主机触点线孔（杜邦线 / 裸线穿出）
LINE_HOLE_DIA = 5.0               # 单孔直径
LINE_HOLE_SPACE = 12.0            # 两孔中心距

# 总体外壳（ESP 腔 + 驱动板腔并排，中间加隔板）
CASE_PAD = 6.0                    # 外壳四周比内部腔大
CASE_H = BOX_ESP[2] + 2 * WALL    # 总高

def get_app():
    app = adsk.core.Application.get()
    ui = app.userInterface
    return app, ui

def create_design(app):
    # 新建一个设计文档
    app.executeTextCommand('Commands.NewEmptyDesign')
    des = adsk.fusion.Design.cast(app.activeProduct)
    return des

def add_box(comp, name, size, center):
    """在指定中心创建一个实心长方体"""
    cx, cy, cz = center
    sx, sy, sz = size
    sketches = comp.sketches
    xy = comp.xYConstructionPlane
    sk = sketches.add(xy)
    lines = sk.sketchCurves.sketchLines
    # 以中心为基准画矩形
    lines.addAsTwoRectangle(
        adsk.core.Point3D.create(cx - sx/2, cy - sy/2, 0),
        adsk.core.Point3D.create(cx + sx/2, cy + sy/2, 0)
    )
    profs = sk.profiles
    ext_input = comp.extrudes.createInput(profs.item(0), adsk.fusion.FeatureOperations.NewBodyFeatureOperation)
    dist = adsk.core.ValueInput.createByReal(sz)
    ext_input.setDistanceExtent(False, dist)
    ext = comp.extrudes.add(ext_input)
    body = ext.bodies.item(0)
    body.name = name
    return body

def cut_box(comp, target_body, tool_size, tool_center, operation_name='Cut'):
    """用一个长方体工具去切割 target_body"""
    # 创建临时工具体
    sketches = comp.sketches
    xy = comp.xYConstructionPlane
    sk = sketches.add(xy)
    lines = sk.sketchCurves.sketchLines
    cx, cy, cz = tool_center
    sx, sy, sz = tool_size
    lines.addAsTwoRectangle(
        adsk.core.Point3D.create(cx - sx/2, cy - sy/2, 0),
        adsk.core.Point3D.create(cx + sx/2, cy + sy/2, 0)
    )
    profs = sk.profiles
    ext_input = comp.extrudes.createInput(profs.item(0), adsk.fusion.FeatureOperations.NewBodyFeatureOperation)
    dist = adsk.core.ValueInput.createByReal(sz)
    ext_input.setDistanceExtent(False, dist)
    ext = comp.extrudes.add(ext_input)
    tool_body = ext.bodies.item(0)

    # Combine 做减法
    combines = comp.combines
    coll = adsk.core.ObjectCollection.create()
    coll.add(tool_body)
    combine_input = combines.createInput(target_body, coll)
    combine_input.operation = adsk.fusion.FeatureOperations.CutFeatureOperation
    combine_input.isKeepToolBodies = False
    combines.add(combine_input)

def add_post(comp, center, radius, height):
    """添加一个圆柱支柱（用于固定板子）"""
    sketches = comp.sketches
    xy = comp.xYConstructionPlane
    sk = sketches.add(xy)
    circles = sk.sketchCurves.sketchCircles
    cx, cy, cz = center
    circles.addByCenterRadius(adsk.core.Point3D.create(cx, cy, 0), radius)
    profs = sk.profiles
    ext_input = comp.extrudes.createInput(profs.item(0), adsk.fusion.FeatureOperations.NewBodyFeatureOperation)
    dist = adsk.core.ValueInput.createByReal(height)
    ext_input.setDistanceExtent(False, dist)
    ext = comp.extrudes.add(ext_input)
    return ext.bodies.item(0)

def add_hole_cylinder(comp, target_body, center, radius, depth, operation_name='CutHole'):
    """用圆柱在目标体上切一个孔"""
    sketches = comp.sketches
    xy = comp.xYConstructionPlane
    sk = sketches.add(xy)
    circles = sk.sketchCurves.sketchCircles
    cx, cy, cz = center
    circles.addByCenterRadius(adsk.core.Point3D.create(cx, cy, 0), radius)
    profs = sk.profiles
    ext_input = comp.extrudes.createInput(profs.item(0), adsk.fusion.FeatureOperations.NewBodyFeatureOperation)
    dist = adsk.core.ValueInput.createByReal(depth)
    ext_input.setDistanceExtent(False, dist)
    ext = comp.extrudes.add(ext_input)
    tool_body = ext.bodies.item(0)
    combines = comp.combines
    coll = adsk.core.ObjectCollection.create()
    coll.add(tool_body)
    combine_input = combines.createInput(target_body, coll)
    combine_input.operation = adsk.fusion.FeatureOperations.CutFeatureOperation
    combine_input.isKeepToolBodies = False
    combines.add(combine_input)

def run(context):
    ui = None
    try:
        app, ui = get_app()
        des = create_design(app)
        comp = des.rootComponent

        # 计算整体外壳尺寸（ESP 腔左，驱动板腔右，中间隔板）
        gap = 6.0  # 两腔中间隔板宽度
        inner_w = BOX_ESP[0] + gap + BOX_DRV[0] + 2 * WALL
        inner_d = max(BOX_ESP[1], BOX_DRV[1]) + 2 * WALL
        outer_w = inner_w + 2 * WALL
        outer_d = inner_d + 2 * WALL

        # 创建外壳实心块
        outer = add_box(comp, '外壳主体', [outer_w, outer_d, CASE_H], (outer_w/2, outer_d/2, CASE_H/2))

        # 1) 切出内部空腔（整体挖空，留底与四壁）
        inner_size = [inner_w, inner_d, CASE_H - WALL]
        inner_center = (outer_w/2, outer_d/2, WALL + (CASE_H - WALL)/2)
        cut_box(comp, outer, inner_size, inner_center, '挖内腔')

        # 2) 中间隔板（ESP 腔与驱动板腔分开）
        # 隔板位置在 ESP 腔右侧
        divider_x = WALL + BOX_ESP[0]
        divider = add_box(comp, '中间隔板', [gap - 2*WALL, inner_d - 2*WALL, CASE_H - WALL*2],
                          (divider_x + gap/2, outer_d/2, WALL + (CASE_H - WALL*2)/2))
        # 把隔板合并到外壳（合并为一个体，方便后续统一切孔）
        combines = comp.combines
        coll2 = adsk.core.ObjectCollection.create()
        coll2.add(divider)
        ci = combines.createInput(outer, coll2)
        ci.operation = adsk.fusion.FeatureOperations.JoinFeatureOperation
        combines.add(ci)

        # 3) ESP32 腔右侧开口（不用封死，方便放入 ESP32）—— 实际做法：在外壳右侧面挖一个和 ESP 腔等大的开口
        # ESP 腔右边界在 x = WALL + BOX_ESP[0] + gap/2 ... 这里简化：在外壳右侧面开一个口
        esp_right_x = WALL + BOX_ESP[0] + gap/2 + BOX_DRV[0]/2  # 暂时不切右侧，保持封闭更美观，装配时可拆盖

        # 4) USB 口（在外壳左侧面，靠前）
        usb_cx = WALL + 8.0
        usb_cy = WALL + 4.0
        add_hole_cylinder(comp, outer, (usb_cx, usb_cy, CASE_H - WALL - 1.5),
                          USB_HOLE[0]/2, WALL + 1.0, 'USB口')

        # 5) 两根主机触点线孔（在外壳右侧面）
        line_y1 = outer_d/2 - LINE_HOLE_SPACE/2
        line_y2 = outer_d/2 + LINE_HOLE_SPACE/2
        line_x = outer_w - WALL/2
        line_z = CASE_H/2
        add_hole_cylinder(comp, outer, (line_x, line_y1, line_z), LINE_HOLE_DIA/2, WALL + 1.0, '线孔1')
        add_hole_cylinder(comp, outer, (line_x, line_y2, line_z), LINE_HOLE_DIA/2, WALL + 1.0, '线孔2')

        # 6) 盖子（可拆卸，比主体小 LID_GAP）
        lid_size = [outer_w - 2*LID_GAP, outer_d - 2*LID_GAP, 3.0]
        lid_center = (outer_w/2, outer_d/2, CASE_H - 1.5)
        lid = add_box(comp, '可拆卸盖子', lid_size, lid_center)
        lid.material = None

        # 7) 在盖子上加几个小凸点作为把手（可选，跳过以保持简单）

        ui.messageBox('ESP32 继电器驱动盒已生成！\n\n外壳尺寸：%.1f x %.1f x %.1f mm\n包含：ESP32 腔、驱动板腔、USB 口、两根触点线孔、可拆卸盖子。\n\n请在“模型”树中查看各部件，可单独导出 STEP 用于 3D 打印。' % (outer_w, outer_d, CASE_H))

    except Exception as e:
        if ui:
            ui.messageBox('脚本执行失败：\n%s' % traceback.format_exc())
