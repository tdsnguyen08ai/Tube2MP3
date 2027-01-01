import io,json
from kid import *; from friends import *; from scenes import *
from playwright.sync_api import sync_playwright
from PIL import Image
import base64
A="/home/claude/nhoc/game/app/src/main/assets/"
font="@font-face{font-family:Baloo;font-weight:800;src:url(data:font/ttf;base64,%s)}"%base64.b64encode(open("baloo.ttf","rb").read()).decode()
LOW={"stance":0,"roar":10,"likeR":0,"likeL":0,"stand":-22}
def body(pose):
    low=LOW[pose]
    if pose=="stand":
        legs=leg(-24,-92,-28,-60,-30,-40,-1)+leg(24,-92,28,-60,30,-40,1); feet=G("translate(-36,-4)",sandal(-1))+G("translate(36,-4)",sandal(1)); ar=arm(-1,-48,-152,-86,-104,1,16); al=arm(1,48,-152,112,-176,1.1,14)
    else:
        legs=leg(-26,-78+low,-112,-88+low,-96,-40,-1)+leg(26,-78+low,112,-88+low,96,-40,1); feet=G("translate(-102,-4)",sandal(-1))+G("translate(102,-4)",sandal(1))
        if pose=="likeR": ar=arm(-1,-48,-152,-96,-112,1,20); al=arm(1,48,-152,156,-166,1.5)
        elif pose=="likeL": ar=arm(-1,-48,-152,-156,-166,1.5); al=arm(1,48,-152,96,-112,1,20)
        elif pose=="roar": ar=arm(-1,-48,-152,-134,-192,1.1,10); al=arm(1,48,-152,134,-192,1.1,10)
        else: ar=arm(-1,-48,-152,-146,-152); al=arm(1,48,-152,146,-152)
    return legs+feet+G(f"translate(0,{low})",ar+al+shirt())
sp={f"body_{p}":(body(p),1.5) for p in LOW}
sp.update({f"head_{f}":(head(f),1.5) for f in FACES}); sp.update({f"acc_{a}":(acc(a),1.5) for a in("nonla","kinh","khan")})
for k,f in FR.items():
    sp[k+"_0"]=(f(False),1.6); sp[k+"_1"]=(f(True),1.6)
def heart(c): return P("M0,34 C-46,4 -44,-34 -20,-34 C-8,-34 0,-26 0,-18 C0,-26 8,-34 20,-34 C44,-34 46,4 0,34Z",c,OUT,6)
sp["heart_1"]=(heart(RED)+P("M-22,-18 C-28,-12 -28,-4 -24,2","none","#FFB3AC",6),1.6); sp["heart_0"]=(heart("#C9BBB0"),1.6)
sp["star_1"]=(star(0,0,34,"#FFC93C",OUT,6)+P("M-10,-12 L-4,-4","none","#FFF3B8",6),2); sp["star_0"]=(star(0,0,34,"#D9CBB6","#A8977F",6),2)
sp["hand"]=(P("M-14,40 C-34,24 -44,6 -36,0 C-30,-4 -22,2 -16,10 L-16,-44 C-16,-56 2,-56 2,-44 L2,-14 C6,-22 18,-20 18,-10 C24,-16 34,-12 34,-4 C40,-8 48,-2 46,8 C46,28 38,44 30,52 L-4,52Z","#fff",OUT,7),1.6)
sp["thumb"]=(fist(1),2)
man={}
with sync_playwright() as p:
    b=p.chromium.launch(executable_path="/usr/bin/google-chrome",args=["--no-sandbox"])
    for name,(svg,k) in sp.items():
        g=b.new_page(viewport={"width":700,"height":700},device_scale_factor=k)
        g.set_content(f'<style>body{{margin:0;background:transparent}}{font}</style><svg xmlns="http://www.w3.org/2000/svg" width="700" height="700"><g id="g" transform="translate(350,500)">{svg}</g></svg>'); g.evaluate("document.fonts.load('800 18px Baloo')"); g.wait_for_timeout(60)
        im=Image.open(io.BytesIO(g.screenshot(omit_background=True))).convert("RGBA"); x0,y0,x1,y1=im.getbbox(); im.crop((x0,y0,x1,y1)).save(A+f"img/{name}.webp",quality=92,method=6)
        man[name]=[round(x0/k-350,2),round(y0/k-500,2),round((x1-x0)/k,2),round((y1-y0)/k,2)]; g.close()
    for name,f in SC.items():
        g=b.new_page(viewport={"width":W,"height":H},device_scale_factor=1.2); g.set_content(f'<style>body{{margin:0}}</style><svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}">{f()}</svg>'); Image.open(io.BytesIO(g.screenshot())).convert("RGB").save(A+f"img/{name}.webp",quality=86,method=6); g.close()
    # icon
    g=b.new_page(viewport={"width":432,"height":432}); g.set_content(f'<style>body{{margin:0;background:transparent}}</style><svg xmlns="http://www.w3.org/2000/svg" width="432" height="432">{G("translate(216,446) scale(.95)",head("roar"))}</svg>'); ic=Image.open(io.BytesIO(g.screenshot(omit_background=True))); 
    b.close()
import os
R0="/home/claude/nhoc/game/app/src/main/res/"; os.makedirs(R0+"drawable-xxxhdpi",exist_ok=True); ic.save(R0+"drawable-xxxhdpi/ic_fg.png",optimize=True)
json.dump(man,open(A+"sprites.json","w"))
