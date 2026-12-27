from pathlib import Path
import subprocess, tempfile, uuid, sys, os
HW = Path(r'D:\projects\PC_Control\ESP32Power\Hardware')
s = (HW / 'ESP32_Driver_Compact.kicad_sch').read_text('utf8')
start = s.index('(lib_symbols'); end = s.index('\n))', start) + 3
lib = s[start:end]
i = lib.index('(symbol "Transistor_BJT:Q_NPN_EBC"')
d = 0
for j in range(i, len(lib)):
    d += lib[j] == '('
    d -= lib[j] == ')'
    if d == 0:
        q = lib[i:j+1]; break
root = str(uuid.uuid4())
body = ('(symbol(lib_id "Transistor_BJT:Q_NPN_EBC")(at 100 100 0)(unit 1)(in_bom yes)(on_board yes)'
        '(uuid "%s")(property "Reference" "Q1" (at 110 90 0)(effects(font(size 1.6 1.6))))'
        '(property "Value" "S8050" (at 110 95 0)(effects(font(size 1.6 1.6))))'
        '(pin "1" (uuid "%s"))(pin "3" (uuid "%s"))(pin "2" (uuid "%s"))'
        '(instances(project "probe"(path "/%s"(reference "Q1")(unit 1)))))'
        % (str(uuid.uuid4()), str(uuid.uuid4()), str(uuid.uuid4()), str(uuid.uuid4()), root))
probe = '(wire(pts (xy 88 100)(xy 94.92 100))(stroke(width 0)(type default))(uuid "%s"))' % str(uuid.uuid4())
doc = ('(kicad_sch(version 20250114)(generator "eeschema")(uuid "%s")(paper "A4")'
       '(title_block(title "probe"))%s\n%s%s(sheet_instances(path "/"(page "1"))))') % (root, lib, body, probe)
p = Path(tempfile.gettempdir()) / 'probe' 
p.mkdir(exist_ok=True)
f = p / 'probe.kicad_sch'
f.write_text(doc, 'utf8')
cli = 'D:/Kicad/bin/kicad-cli.exe'
r = Path(tempfile.gettempdir()) / 'probe.rpt'
subprocess.run([cli, 'sch', 'erc', '-o', str(r), str(f)], check=True)
print(r.read_text('utf8'))
