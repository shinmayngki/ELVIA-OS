import sys; sys.path.insert(0,'.')
from vehicles import VEHICLES
from playwright.sync_api import sync_playwright
from PIL import Image, ImageDraw, ImageFont
import io, base64
B64={}
def bg(path):
    if path not in B64: B64[path]='data:image/png;base64,'+base64.b64encode(open(path,'rb').read()).decode()
    return B64[path]
crops={}
with sync_playwright() as p:
    b=p.chromium.launch(executable_path="/usr/bin/google-chrome"); pg=b.new_page(viewport={"width":1280,"height":720})
    for th in ("day","night"):
        for bgname in ("15_bg_city","16_bg_highway"):
            for k,(lab,fn) in VEHICLES.items():
                html=f'<html><body style="margin:0"><img src="{bg(f"/tmp/v2/{th}_{bgname}.png")}" style="position:absolute;left:0;top:0"><div style="position:absolute;left:{640-62}px;top:{530-62}px;width:124px;height:124px"><div style="zoom:1.3">{fn()}</div></div></body></html>'
                pg.set_content(html); pg.wait_for_timeout(150)
                crops[(th,bgname,k)]=Image.open(io.BytesIO(pg.screenshot(clip={"x":440,"y":390,"width":400,"height":260})))
            # 전체 화면 예시 (A안)
            fn=VEHICLES["car-puck-glow"][1]
            pg.set_content(f'<html><body style="margin:0"><img src="{bg(f"/tmp/v2/{th}_{bgname}.png")}" style="position:absolute"><div style="position:absolute;left:{640-62}px;top:{530-62}px"><div style="zoom:1.3">{fn()}</div></div></body></html>')
            pg.wait_for_timeout(150); pg.screenshot(path=f"/tmp/design/vehicle_full_{th}_{bgname[3:]}.png")
    b.close()
font=ImageFont.truetype("/usr/share/fonts/opentype/noto/NotoSerifCJK-Bold.ttc",22) if __import__('os').path.exists("/usr/share/fonts/opentype/noto/NotoSerifCJK-Bold.ttc") else ImageFont.load_default()
for bgname,title in (("15_bg_city","도심"),("16_bg_highway","고속도로")):
    keys=list(VEHICLES)
    W,H=400,260; sheet=Image.new("RGB",(W*4+50,(H+40)*4+20),"#1A2030"); d=ImageDraw.Draw(sheet)
    for i,k in enumerate(keys):
        for j,th in enumerate(("day","night")):
            col=i%4; row=(i//4)*2+j
            x=10+col*(W+10); y=10+row*(H+40)
            sheet.paste(crops[(th,bgname,k)],(x,y+34))
            d.text((x+4,y+4),f"{VEHICLES[k][0]} · {'낮' if th=='day' else '밤'}",fill="#E3EAF5",font=font)
    sheet.save(f"/tmp/design/vehicle_compare_{bgname[3:]}.png")
print("ok")
