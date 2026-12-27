from pathlib import Path
import re, uuid, subprocess, tempfile, os, sys, math

HW = Path(r'D:\projects\PC_Control\ESP32Power\Hardware')
src = HW / 'ESP32_Power_Switch_BJT.kicad_sch'
s = src.read_text(encoding='utf8')

# Reuse the already-verified library symbol definitions
start = s.index('(lib_symbols')
end = s.index('\n))', start) + 3
lib_block = s[start:end]

def block(name):
    i = lib_block.index('(symbol "%s"' % name)
    depth = 0
    for j in range(i, len(lib_block)):
        if lib_block[j] == '(':
            depth += 1
        elif lib_block[j] == ')':
            depth -= 1
            if depth == 0:
                return lib_block[i:j + 1]
    raise ValueError(name)

U = lambda: str(uuid.uuid4())
root = U()
items = []

def sym(lib_id, at, rot, ref, val, pins, ref_at, val_at):
    pin_txt = ''.join('(pin "%s" (uuid "%s"))' % (n, U()) for n in pins)
    items.append(
        '(symbol(lib_id "%s")(at %.2f %.2f %d)(unit 1)(in_bom yes)(on_board yes)(uuid "%s")'
        '(property "Reference" "%s" (at %.2f %.2f 0)(effects(font(size 1.6 1.6))))'
        '(property "Value" "%s" (at %.2f %.2f 0)(effects(font(size 1.6 1.6))))%s'
        '(instances(project "ESP32_Driver_Compact"(path "/%s"(reference "%s")(unit 1)))))'
        % (lib_id, at[0], at[1], rot, U(), ref, ref_at[0], ref_at[1], val, val_at[0], val_at[1], pin_txt, root, ref)
    )

def wire(*pts):
    p = ''.join('(xy %.2f %.2f)' % (x, y) for x, y in pts)
    items.append('(wire(pts %s)(stroke(width 0)(type default))(uuid "%s"))' % (p, U()))

def junction(x, y):
    items.append('(junction(at %.2f %.2f)(diameter 0)(color 0 0 0 0)(uuid "%s"))' % (x, y, U()))

def label(name, x, y, dx=1.27):
    items.append('(label "%s"(at %.2f %.2f 0)(effects(font(size 1.4 1.4))(justify left bottom))(uuid "%s"))' % (name, x, y, U()))

def text(t, x, y, size=1.8, color='30 69 104 1'):
    items.append('(text "%s"(exclude_from_sim no)(at %.2f %.2f 0)(effects(font(face "Microsoft YaHei")(size %.2f %.2f)(color %s))(justify left))(uuid "%s"))' % (t, x, y, size, size, color, U()))

# ---------------- placement (mm, 1.27 grid) ----------------
sym('Connector_Generic:Conn_01x03', (35.56, 76.20), 180, 'J1', 'ESP32', ['1', '2', '3'], (33.02, 91.44), (33.02, 95.25))
sym('Device:R', (58.42, 76.20), 90, 'R1', '330R', ['1', '2'], (55.88, 71.12), (55.88, 73.66))
sym('Device:R', (66.04, 82.55), 0, 'R2', '10k', ['1', '2'], (70.49, 81.28), (70.49, 83.82))
sym('Transistor_BJT:Q_NPN_EBC', (76.20, 76.20), 0, 'Q1', 'S8050', ['1', '3', '2'], (83.82, 69.85), (83.82, 72.39))
sym('Device:D', (88.90, 43.18), 270, 'D1', '1N5819', ['1', '2'], (80.01, 41.91), (80.01, 44.45))
sym('Relay:SANYOU_SRD_Form_C', (99.06, 43.18), 0, 'K1', 'SRD-05VDC-SL-C', ['5', '2', '4', '1', '3'], (99.06, 19.05), (99.06, 21.59))
sym('Connector_Generic:Conn_01x02', (114.30, 71.12), 0, 'J2', 'PWR_SW', ['1', '2'], (116.84, 59.69), (116.84, 62.23))

# GPIO26 -> R1 -> base node -> Q1.B, with R2 pull-down
wire((40.64, 76.20), (54.61, 76.20))
wire((62.23, 76.20), (71.12, 76.20))
wire((66.04, 76.20), (66.04, 78.74))
junction(66.04, 76.20)
label('GPIO26', 44.45, 76.20)

# GND rail
wire((40.64, 78.74), (40.64, 86.36))
wire((40.64, 86.36), (78.74, 86.36))
wire((78.74, 86.36), (78.74, 81.28))
junction(66.04, 86.36)
label('GND', 45.72, 86.36)

# 5V rail
wire((40.64, 73.66), (40.64, 27.94))
wire((40.64, 27.94), (93.98, 27.94))
wire((93.98, 27.94), (93.98, 35.56))
wire((88.90, 27.94), (88.90, 39.37))
junction(88.90, 27.94)
label('USB_5V', 45.72, 27.94)

# coil low / collector node
wire((78.74, 71.12), (78.74, 57.15))
wire((78.74, 57.15), (93.98, 57.15))
wire((93.98, 57.15), (93.98, 50.80))
wire((93.98, 50.80), (88.90, 50.80))
wire((88.90, 50.80), (88.90, 46.99))
junction(93.98, 50.80)
junction(88.90, 50.80)

# contacts to J2
wire((104.14, 50.80), (104.14, 71.12))
wire((104.14, 71.12), (109.22, 71.12))
wire((106.68, 35.56), (121.92, 35.56))
wire((121.92, 35.56), (121.92, 73.66))
wire((121.92, 73.66), (109.22, 73.66))
label('PWR_A', 106.68, 71.12)
label('PWR_B', 123.19, 55.88)
items.append('(no_connect(at 101.60 35.56)(uuid "%s"))' % U())

text('PC CONTROL    /    驱动板（紧凑版）', 12.70, 12.70, 3.0, '30 69 104 1')
text('S8050 + SRD-05VDC-SL-C，R1 330Ω，R2 10kΩ，D1 1N5819', 12.70, 17.78, 1.9)
text('J1：3 = 5V，2 = GPIO26，1 = GND', 12.70, 100.33, 1.7)
text('J2：COM、NO 无源触点，接主机按键两端', 12.70, 104.14, 1.7)
text('按功能接线，不代表实物引脚排列', 12.70, 107.95, 1.7, '165 59 28 1')
text('焊接前核对 S8050 与继电器实物脚序', 12.70, 111.76, 1.7, '165 59 28 1')

body = '\n'.join(items)
doc = ('(kicad_sch(version 20250114)(generator "eeschema")(uuid "%s")(paper "A5")'
       '(title_block(title "ESP32 - Compact Relay Driver")(rev "2.0")(company "PC_Control"))%s\n%s'
       '(sheet_instances(path "/"(page "1"))))') % (root, lib_block, body)

out = HW / 'ESP32_Driver_Compact.kicad_sch'
out.write_text(doc, encoding='utf8')

cli = 'D:/Kicad/bin/kicad-cli.exe'
with tempfile.TemporaryDirectory() as t:
    rpt = Path(t) / 'erc.rpt'
    net = Path(t) / 'out.net'
    subprocess.run([cli, 'sch', 'erc', '-o', str(rpt), str(out)], check=True)
    print(rpt.read_text('utf8'))
    subprocess.run([cli, 'sch', 'export', 'netlist', '-o', str(net), str(out)], check=True)
    print(net.read_text('utf8').split('(nets')[-1])
    subprocess.run([cli, 'sch', 'export', 'pdf', '-o', str(out.with_suffix('.pdf')), str(out)], check=True)

sys.path.insert(0, os.environ['TEMP'] + '/pcpower_render')
import pypdfium2 as pdf
pdf.PdfDocument(str(out.with_suffix('.pdf')))[0].render(scale=3).to_pil().save(out.with_suffix('.png'))
print('OK', out)
