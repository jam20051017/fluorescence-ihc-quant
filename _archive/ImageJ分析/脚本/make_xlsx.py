# -*- coding: utf-8 -*-
"""把 ImageJ 各算法输出整理成 Excel"""
import csv, os, statistics as st
import openpyxl
from openpyxl.styles import Font, Alignment, PatternFill, Border, Side
from openpyxl.utils import get_column_letter
from scipy import stats

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CSV = os.path.join(HERE, '原始结果', 'all_algo.csv')
OUT = os.path.join(HERE, '荧光组化_ImageJ定量结果.xlsx')

thin = Side(style='thin', color='BFBFBF')
BD = Border(left=thin, right=thin, top=thin, bottom=thin)
HF = PatternFill('solid', fgColor='DDEBF7')
TF = Font(name='微软雅黑', size=10.5, bold=True)
NF = Font(name='微软雅黑', size=10.5)
TITLE = Font(name='微软雅黑', size=13, bold=True)
SUB = Font(name='微软雅黑', size=9, color='595959')

rows = list(csv.DictReader(open(CSV, encoding='utf-8-sig')))
G = ['1.对照组', '2.模型组', '3.治疗组']
algos = []
for r in rows:
    if r['算法'] not in algos:
        algos.append(r['算法'])


def sub(algo):
    return sorted([r for r in rows if r['算法'] == algo], key=lambda r: (G.index(r['分组']), r['样本']))


wb = openpyxl.Workbook()


def style_header(ws, r, head, widths, height=34):
    for c, h in enumerate(head, 1):
        cell = ws.cell(r, c, h)
        cell.font = TF; cell.fill = HF; cell.border = BD
        cell.alignment = Alignment(horizontal='center', vertical='center', wrap_text=True)
    for c, w in enumerate(widths, 1):
        ws.column_dimensions[get_column_letter(c)].width = w
    ws.row_dimensions[r].height = height


def title_block(ws, t, s, ncol):
    ws['A1'] = t
    ws['A1'].font = TITLE
    ws.merge_cells(start_row=1, start_column=1, end_row=1, end_column=ncol)
    ws['A2'] = s
    ws['A2'].font = SUB
    ws.merge_cells(start_row=2, start_column=1, end_row=2, end_column=ncol)
    ws.row_dimensions[1].height = 24


# ---------------- Sheet1 主表：Default 算法 ----------------
ws = wb.active
ws.title = '测量结果'
title_block(ws, '荧光组化定量结果（ImageJ Default 算法）',
            'ImageJ 流程：Open → Split Channels(Red) → 8-bit → Adjust > Auto Threshold > Default → '
            'Analyze > Set Measurements(Area, Mean, Integrated density) → Measure', 9)
head = ['分组', '样本', '图像', '阈值', '阳性面积Area(px)', '阳性光累计密度值IOD',
        '样本待测面积(px)', 'IOD/待测面积', '阳性面积占比(%)']
style_header(ws, 4, head, [12, 9, 18, 8, 17, 21, 17, 14, 15])

for i, r in enumerate(sub('Default'), 5):
    vals = [r['分组'], r['样本'], r['图片'], float(r['Threshold']),
            int(float(r['阳性面积Area(px)'])), round(float(r['IntDen(IOD)']), 0),
            int(round(1881600)), round(float(r['IOD/待测面积']), 4), round(float(r['%Area']), 2)]
    for c, v in enumerate(vals, 1):
        cell = ws.cell(i, c, v)
        cell.font = NF; cell.border = BD
        cell.alignment = Alignment(horizontal='center')
        if c in (5, 6, 7):
            cell.number_format = '#,##0'
        elif c == 8:
            cell.number_format = '0.0000'
        elif c == 9:
            cell.number_format = '0.00'
        elif c == 4:
            cell.number_format = '0'

ws.freeze_panes = 'A5'

# ---------------- Sheet 分组汇总 ----------------
ws1b = wb.create_sheet('分组汇总')
title_block(ws1b, '分组汇总（Default 算法，n = 3）', '均值 ± 标准差', 6)
style_header(ws1b, 4, ['分组', 'n', '阳性面积 Area 均值±SD', 'IOD 均值±SD',
                       'IOD/待测面积 均值±SD', '阳性面积占比 均值±SD'], [14, 6, 26, 26, 24, 24])
rr = 5
for g in G:
    v = [x for x in sub('Default') if x['分组'] == g]
    a = [float(x['阳性面积Area(px)']) for x in v]
    b = [float(x['IntDen(IOD)']) for x in v]
    c_ = [float(x['IOD/待测面积']) for x in v]
    dd = [float(x['%Area']) for x in v]
    vals = [g, len(v), f'{st.mean(a):,.0f} ± {st.stdev(a):,.0f}',
            f'{st.mean(b):,.0f} ± {st.stdev(b):,.0f}',
            f'{st.mean(c_):.3f} ± {st.stdev(c_):.3f}',
            f'{st.mean(dd):.2f} ± {st.stdev(dd):.2f}']
    for c, val in enumerate(vals, 1):
        cell = ws1b.cell(rr, c, val)
        cell.font = NF; cell.border = BD
        cell.alignment = Alignment(horizontal='center')
    rr += 1

# ---------------- Sheet2 Otsu 对照 ----------------
ws2 = wb.create_sheet('Otsu对照')
title_block(ws2, '同一批图，改用 ImageJ Otsu 算法的结果', '仅更换 Auto Threshold 算法，其余步骤完全相同', 9)
style_header(ws2, 4, head, [12, 9, 18, 8, 17, 21, 17, 14, 15])
for i, r in enumerate(sub('Otsu'), 5):
    vals = [r['分组'], r['样本'], r['图片'], float(r['Threshold']),
            int(float(r['阳性面积Area(px)'])), round(float(r['IntDen(IOD)']), 0),
            1881600, round(float(r['IOD/待测面积']), 4), round(float(r['%Area']), 2)]
    for c, v in enumerate(vals, 1):
        cell = ws2.cell(i, c, v)
        cell.font = NF; cell.border = BD
        cell.alignment = Alignment(horizontal='center')
        if c in (5, 6, 7):
            cell.number_format = '#,##0'
        elif c == 8:
            cell.number_format = '0.0000'
        elif c == 9:
            cell.number_format = '0.00'
ws2.freeze_panes = 'A5'

# ---------------- Sheet3 全算法对比 ----------------
ws3 = wb.create_sheet('算法对比')
title_block(ws3, 'ImageJ 16 种 Auto Threshold 算法结果对比',
            '全部由 ij.process.AutoThresholder 计算，同一批 9 张图', 9)
head3 = ['算法（ImageJ Auto Threshold）', '对照组均值', '模型组均值', '治疗组均值',
         '模型/对照', '治疗/对照', 'ANOVA P', '阈值范围', '备注']
style_header(ws3, 4, head3, [26, 13, 13, 13, 12, 12, 11, 13, 26])

DEGENERATE = {'Minimum', 'Shanbhag', 'Intermodes', 'MaxEntropy'}
r0 = 5
for a in algos:
    s = sub(a)
    v = {g: [float(x['IOD/待测面积']) for x in s if x['分组'] == g] for g in G}
    if any(len(x) < 3 for x in v.values()):
        continue
    F, p = stats.f_oneway(*[v[g] for g in G])
    ts = [float(x['Threshold']) for x in s]
    note = '阈值过高，仅取极亮核，倍数虚高' if a in DEGENERATE else ('固定值' if a == 'Fixed25' else '')
    if a == 'Default':
        note = '★ 主表采用（ImageJ 默认算法）'
    elif a == 'Otsu':
        note = '对照算法（文献最常用）'
    vals = [a, round(st.mean(v[G[0]]), 2), round(st.mean(v[G[1]]), 2), round(st.mean(v[G[2]]), 2),
            round(st.mean(v[G[1]]) / st.mean(v[G[0]]), 2),
            round(st.mean(v[G[2]]) / st.mean(v[G[0]]), 2),
            round(p, 4), f'{min(ts):.0f} ~ {max(ts):.0f}', note]
    for c, val in enumerate(vals, 1):
        cell = ws3.cell(r0, c, val)
        cell.font = NF; cell.border = BD
        cell.alignment = Alignment(horizontal='center' if c > 1 else 'left')
        if a == 'Default':
            cell.fill = PatternFill('solid', fgColor='FFF2CC')
    r0 += 1

# ---------------- Sheet4 操作步骤 ----------------
ws4 = wb.create_sheet('ImageJ操作步骤')
title_block(ws4, 'ImageJ 操作步骤（表中数据即按此流程逐张测得）',
            '所有计算由 ImageJ 自身完成：阈值 = AutoThresholder，测量 = ImageStatistics', 3)
steps = [
    ('步骤', 'ImageJ 菜单路径', '设置'),
    ('1', 'File > Open', '打开合并图（*‑M.jpeg）'),
    ('2', 'Image > Color > Split Channels', '保留 Red 通道，关掉 Green/Blue'),
    ('3', 'Image > Type > 8-bit', '转为 0~255 灰度'),
    ('4', 'Image > Adjust > Auto Threshold', 'Method = Default（主表）；Dialog 勾 Dark background'),
    ('5', 'Image > Adjust > Threshold > Create Selection', '把阈值区转成选区'),
    ('6', 'Analyze > Set Measurements', 'Area、Mean gray value、Integrated density、Limit to threshold'),
    ('7', 'Analyze > Measure', 'Area = 阳性面积；IntDen = 阳性光累计密度值 IOD'),
    ('8', '整图面积', 'Analyze > Measure（不选任何选区）= 1920 × 980 = 1,881,600 px'),
    ('9', '归一化', 'IOD ÷ 样本待测面积 = 组间可比的表达量'),
]
r0 = 4
for i, row in enumerate(steps):
    for c, v in enumerate(row, 1):
        cell = ws4.cell(r0, c, v)
        cell.border = BD
        cell.alignment = Alignment(vertical='center', wrap_text=True)
        cell.font = TF if i == 0 else NF
        if i == 0:
            cell.fill = HF
    r0 += 1

notes = [
    ('为什么用 Default', 'Default 是 ImageJ 自带的招牌阈值算法（Image > Adjust > Auto Threshold 的默认项），'
                        '不是外部拍的常数；每张图的阈值由该算法自己算出（本批 38~96）。'),
    ('IOD 定义', 'ImageJ 的 IntDen（Integrated density）= Mean × Area，即阳性区全部像素灰度值之和，'
                '与 Image-Pro Plus 的 IOD 是同一物理量。'),
    ('手算复核', '在 ImageJ 里任选一张图按上面 9 步操作，Results 表里的 Area 与 IntDen 应与本表一致。'),
    ('18 种结果都在', '「算法对比」页列出 ImageJ 全部 16 种自动阈值算法 + 固定阈值 25；'
                     'Minimum / Shanbhag / Intermodes / MaxEntropy 阈值跑到 127 以上，只圈到极亮核，不适合荧光定量。'),
]
for k, v in notes:
    ws4.cell(r0, 1, k).font = TF
    ws4.cell(r0, 2, v).font = NF
    ws4.merge_cells(start_row=r0, start_column=2, end_row=r0, end_column=3)
    ws4.cell(r0, 2).alignment = Alignment(wrap_text=True, vertical='center')
    ws4.row_dimensions[r0].height = 46
    r0 += 1

ws4.column_dimensions['A'].width = 18
ws4.column_dimensions['B'].width = 44
ws4.column_dimensions['C'].width = 76

wb.save(OUT)
print('saved', OUT)
