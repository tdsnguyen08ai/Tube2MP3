import math
OUT="#2B1D26"; SKIN="#F7CBA2"; SHD="#E59F78"; BLUSH="#F58F7C"; HAIR="#211C28"; HAIRL="#4A4258"
TEE="#FFF0A0"; TEES="#EFD26B"; BLUE="#2F6FE0"; PANT="#5E6E6C"; PANTS="#46534F"; BLACK="#1E1B22"; RED="#F0483E"
def P(d,f="none",s=OUT,w=6,x=""): return f'<path d="{d}" fill="{f}" stroke="{s}" stroke-width="{w}" stroke-linejoin="round" stroke-linecap="round" {x}/>'
def C(x,y,r,f,s="none",w=0): return f'<circle cx="{x}" cy="{y}" r="{r}" fill="{f}" stroke="{s}" stroke-width="{w}"/>'
def E(x,y,a,b,f,s="none",w=0,x2=""): return f'<ellipse cx="{x}" cy="{y}" rx="{a}" ry="{b}" fill="{f}" stroke="{s}" stroke-width="{w}" {x2}/>'
def star(x,y,r,f,s="none",w=0,rot=-90):
    p=[]
    for i in range(10):
        a=math.radians(rot+36*i); q=r if i%2==0 else r*.48
        p.append(f"{x+q*math.cos(a):.1f},{y+q*math.sin(a):.1f}")
    return f'<polygon points="{" ".join(p)}" fill="{f}" stroke="{s}" stroke-width="{w}" stroke-linejoin="round"/>'
def G(t,s): return f'<g transform="{t}">{s}</g>'

def sandal(side):
    # mũi dép hướng ra ngoài
    s =P("M-34,6 C-36,-6 -20,-10 0,-10 C26,-12 46,-8 48,4 C49,13 40,15 6,15 C-22,15 -33,14 -34,6Z",BLACK)
    s+=P("M-32,8 C-10,11 24,12 47,6","none","#5A5562",4)
    s+=E(33,-7,15,9,SKIN,OUT,5)
    s+=P("M30,-10 L31,-4 M38,-9 L39,-3","none",SHD,3)
    s+=P("M-22,-6 C-20,-30 2,-36 22,-20 C27,-14 27,-6 24,-2 C8,4 -8,4 -22,-6Z",BLACK)
    s+=star(3,-14,10,"#FFC93C")+star(-11,-10,5,RED)+star(16,-10,5,"#57A8FF")
    return G(f"scale({side},1)",s)

def leg(hx,hy,kx,ky,ax,ay,side):
    d=f"M{hx},{hy} Q{kx},{ky} {ax},{ay}"
    s =P(f"M{ax},{ay-8} L{ax+side*2},{ay+20}","none",OUT,31)+P(f"M{ax},{ay-8} L{ax+side*2},{ay+20}","none",SKIN,20)
    s+=P(d,"none",OUT,60)+P(d,"none",PANT,48)
    # nếp đùi
    if abs(kx-hx)>40: s+=P(f"M{hx+side*30},{hy+22} Q{hx+side*44},{hy+14} {hx+side*56},{hy+20}","none",PANTS,4)
    # viền trắng đen bên ngoài
    o=f"M{hx+side*12},{hy-19} Q{kx+side*25},{ky-20} {ax+side*19},{ay-2}"
    s+=P(o,"none",BLACK,10)+P(o,"none","#FFFFFF",5,'stroke-dasharray="6 9"')
    # bo gấu
    s+=P(f"M{ax-25},{ay-3} L{ax+25},{ay-3} L{ax+21},{ay+11} L{ax-21},{ay+11}Z",PANTS,OUT,5)
    s+="".join(P(f"M{ax+i},{ay} l0,8","none",OUT,2.5) for i in(-12,-4,4,12))
    return s

def fist(side,big=1):
    # bàn tay giơ ngón cái
    s =P("M-4,-10 C-8,-30 -8,-44 2,-50 C12,-54 18,-44 15,-32 L13,-8Z",SKIN)
    s+=P("M-20,-10 C-22,-18 -12,-20 2,-19 C18,-19 25,-14 25,0 C25,16 16,21 0,21 C-16,21 -21,12 -20,-10Z",SKIN)
    s+=P("M23,-8 L6,-8 M24,2 L6,2 M22,12 L6,12","none",OUT,4)
    s+=P("M-13,13 C-6,17 2,17 8,16","none",SHD,4)
    return G(f"scale({side*big},{big})",s)

def arm(side,sx,sy,hx,hy,big=1,bend=0):
    d=f"M{sx},{sy} Q{(sx+hx)/2},{(sy+hy)/2+bend} {hx},{hy}"
    s=P(d,"none",OUT,31)+P(d,"none",SKIN,20)
    ang=math.degrees(math.atan2(hy-sy,(hx-sx)*side))
    sl=P("M-26,-23 C0,-28 26,-26 44,-22 C50,-6 50,14 42,30 C20,30 -8,26 -28,24Z",TEE)
    sl+=P("M37,-16 C42,-4 41,12 36,24","none",TEES,4)
    s+=G(f"translate({hx},{hy})",fist(side,big))
    s+=G(f"translate({sx},{sy}) scale({side},1) rotate({ang:.1f})",sl)
    return s

def shirt():
    s =P("M-50,-176 C-30,-184 30,-184 50,-176 C62,-160 58,-120 62,-78 C50,-66 36,-76 22,-66 C8,-58 -10,-70 -24,-64 C-40,-58 -52,-70 -62,-78 C-58,-120 -62,-160 -50,-176Z",TEE)
    s+=P("M-46,-92 C-34,-84 -22,-90 -12,-82 M44,-96 C36,-88 26,-92 18,-86 M-50,-112 C-44,-108 -38,-108 -34,-110","none",TEES,5)
    s+='<g font-family="Baloo" font-weight="800" fill="%s" text-anchor="middle">'%BLUE
    for ch,x,y,r in zip("ALWAYS",(-26,-16,-3,10,21,31),(-127,-132,-135,-133,-129,-122),(-22,-14,-4,6,14,24)):
        s+=f'<text transform="translate({x},{y}) rotate({r})" font-size="18">{ch}</text>'
    s+='<text x="3" y="-115" font-size="18">BE</text><text x="3" y="-99" font-size="18" letter-spacing="1">KIND</text></g>'
    return s

def hair_back(): 
    return P("M-84,-236 C-96,-300 -50,-338 4,-336 C60,-336 96,-298 86,-236 C84,-222 76,-214 72,-212 L-72,-212 C-78,-216 -82,-224 -84,-236Z",HAIR)
def hair_front():
    s=P("M-82,-246 C-90,-300 -56,-330 -30,-336 C-34,-346 -32,-354 -26,-360 C-22,-352 -16,-348 -12,-346 C-14,-360 -8,-372 2,-380 C2,-368 6,-358 12,-352 C16,-360 24,-366 34,-366 C28,-358 28,-350 30,-342 C38,-346 46,-346 52,-342 C46,-338 44,-334 44,-330 C76,-316 92,-286 84,-246 C80,-256 76,-266 70,-274 C64,-268 58,-262 50,-260 C50,-268 46,-276 40,-282 C32,-272 20,-264 8,-262 C10,-270 8,-276 2,-282 C-8,-272 -22,-264 -36,-262 C-34,-270 -36,-276 -40,-280 C-52,-274 -60,-266 -66,-258 C-72,-256 -78,-252 -82,-246Z",HAIR)
    s+=P("M-56,-302 C-46,-316 -32,-322 -18,-324 M34,-320 C48,-314 58,-304 64,-292","none",HAIRL,6)
    return s
def ear(s): return G(f"translate({s*84},-226) scale({s},1)",P("M-8,-20 C10,-32 26,-18 22,2 C19,18 6,24 -8,16Z",SKIN)+P("M2,-10 C12,-14 14,0 6,6","none",SHD,5))

def teeth(d,clip,mid,xs,top,bot):
    s=f'<clipPath id="{clip}"><path d="{d}"/></clipPath>'
    return s
_n=[0]
def mouth(kind):
    _n[0]+=1; c=f"m{_n[0]}"
    def open_(d,inner): return f'<clipPath id="{c}"><path d="{d}"/></clipPath>'+P(d,"#8E2A3A",OUT,1)+f'<g clip-path="url(#{c})">{inner}</g>'+P(d)
    if kind=="roar":
        d="M-40,-206 C-24,-216 24,-216 40,-206 C48,-192 42,-172 28,-168 C10,-163 -10,-163 -28,-168 C-42,-172 -48,-192 -40,-206Z"
        t=E(0,-180,24,10,"#F0727A")+P("M-50,-218 L50,-218 L50,-197 C20,-201 -20,-201 -50,-197Z","#FFFFFF",OUT,4)+P("M-50,-160 L50,-160 L50,-179 C20,-174 -20,-174 -50,-179Z","#FFFFFF",OUT,4)
        t+="".join(P(f"M{x},-218 L{x},-199 M{x},-176 L{x},-160","none",OUT,3) for x in(-24,-8,8,24))
        return open_(d,t)
    if kind=="grit":
        d="M-32,-200 C-16,-206 16,-206 32,-200 C37,-190 34,-178 27,-175 C10,-171 -10,-171 -27,-175 C-34,-178 -37,-190 -32,-200Z"
        return open_(d,f'<rect x="-50" y="-215" width="100" height="50" fill="#fff"/>'+P("M-40,-188 L40,-188 M-20,-210 V-165 M-7,-210 V-165 M7,-210 V-165 M20,-210 V-165","none",OUT,3))
    if kind=="grin":
        d="M-38,-206 C-14,-198 14,-198 38,-206 C38,-178 20,-164 0,-164 C-20,-164 -38,-178 -38,-206Z"
        return open_(d,E(0,-166,20,13,"#F0727A")+P("M-50,-220 L50,-220 L50,-196 C20,-189 -20,-189 -50,-196Z","#fff",OUT,4))
    if kind=="o": return E(0,-184,13,16,"#8E2A3A",OUT,6)+E(0,-176,8,6,"#F0727A")
    if kind=="sad": return P("M-22,-176 C-12,-192 12,-192 22,-176")+P("M-8,-170 C-2,-173 4,-173 8,-170","none",SHD,4)
    if kind=="yawn":
        d="M-18,-198 C-8,-208 8,-208 18,-198 C24,-178 14,-164 0,-164 C-14,-164 -24,-178 -18,-198Z"
        return open_(d,E(0,-168,14,10,"#F0727A"))
def eyes(kind):
    def both(f): return "".join(G(f"scale({s},1)",f) for s in(-1,1))
    wh=lambda ry,p,py:E(36,-236,16,ry,"#fff",OUT,5)+E(33,py,p,p+1,OUT)+C(36,py-4,3,"#fff")
    if kind=="fierce":
        return both(P("M18,-236 C26,-246 44,-250 56,-246 C56,-234 44,-226 32,-228 C26,-229 21,-231 18,-236Z","#fff",OUT,5)+C(38,-237,7,OUT)+C(40,-240,2.4,"#fff")
            +P("M10,-250 C26,-252 46,-264 62,-274","none",HAIR,13)+P("M20,-222 C30,-217 42,-218 50,-222","none",SHD,4))+P("M-7,-246 L-3,-236 M7,-246 L3,-236 M-10,-222 C-5,-226 5,-226 10,-222","none",SHD,5)
    if kind=="focus":
        return both(wh(11,8,-234)+P("M14,-252 C28,-252 46,-258 58,-264","none",HAIR,12))+P("M-5,-250 L-2,-242 M5,-250 L2,-242","none",SHD,5)
    if kind=="happy": return both(P("M20,-228 C26,-246 46,-246 52,-228","none",OUT,8)+P("M22,-262 C32,-270 46,-270 54,-262","none",HAIR,11))
    if kind=="wide": return both(E(36,-234,17,20,"#fff",OUT,5)+C(36,-233,8,OUT)+C(39,-237,3,"#fff")+P("M20,-268 C30,-278 46,-278 56,-268","none",HAIR,11))
    if kind=="sad": return both(E(36,-232,15,17,"#fff",OUT,5)+C(34,-227,9,OUT)+C(37,-231,3.5,"#fff")+P("M18,-264 C30,-262 44,-256 54,-248","none",HAIR,11))+P("M52,-214 C46,-204 50,-196 56,-196 C62,-196 64,-204 52,-214Z","#7CC8FF","#3A8FD0",3)
    if kind=="sleepy": return both(P("M20,-232 C28,-224 44,-224 52,-232","none",OUT,8)+P("M20,-256 C32,-260 44,-260 54,-254","none",HAIR,11))
FACES={"roar":("fierce","roar"),"grin":("happy","grin"),"focus":("focus","grit"),"wow":("wide","o"),"oops":("sad","sad"),"sleepy":("sleepy","yawn")}
def acc(kind):
    if kind=="nonla":
        s=P("M-118,-282 C-70,-318 -34,-366 0,-410 C34,-366 70,-318 118,-282 C70,-262 -70,-262 -118,-282Z","#F4DFA6")
        s+=P("M-84,-296 C-40,-282 40,-282 84,-296 M-60,-318 C-28,-306 28,-306 60,-318 M-36,-346 C-16,-338 16,-338 36,-346","none","#D9B567",5)
        return s+P("M0,-400 L-46,-278 M0,-400 L46,-278","none","#D9B567",3)
    if kind=="kinh":
        g="M10,-254 C30,-260 56,-258 66,-250 C66,-226 54,-214 38,-214 C22,-214 12,-226 10,-254Z"
        return P("M-12,-246 L12,-246 M-66,-246 L-84,-238 M66,-246 L84,-238","none",OUT,9)+"".join(G(f"scale({s},1)",P(g,"#22263C",OUT,7)+P("M24,-246 L36,-246","none","#7E9BFF",6)) for s in(-1,1))
    if kind=="khan":
        s=P("M40,-162 C66,-152 84,-126 82,-98 L106,-106 C106,-136 88,-166 58,-174Z",RED)+P("M86,-112 L102,-118","none","#fff",5)
        return s+P("M-54,-176 C-30,-160 30,-160 54,-176 C62,-166 58,-154 46,-150 C18,-143 -18,-143 -46,-150 C-58,-154 -62,-166 -54,-176Z",RED)+P("M-32,-154 C-10,-150 10,-150 32,-154","none","#fff",4)
    return ""
def head(face,a=()):
    e,m=FACES[face]
    s=hair_back()+ear(-1)+ear(1)
    s+=P("M-82,-250 C-86,-196 -56,-154 0,-154 C56,-154 86,-196 82,-250 C78,-300 -78,-300 -82,-250Z",SKIN)
    s+=E(-58,-206,13,8,BLUSH,x2='opacity=".55"')+E(58,-206,13,8,BLUSH,x2='opacity=".55"')
    s+=eyes(e)+P("M-7,-214 C-3,-209 3,-209 7,-214","none",SHD,5)+mouth(m)+hair_front()
    for k in a:
        if k!="khan": s+=acc(k)
    return s
def kid(face="roar",pose="stance",a=()):
    low={"stance":0,"roar":10,"likeR":0,"stand":-22}[pose]
    sh=E(0,10,150 if pose!="stand" else 80,16,"#000",x2='opacity=".16"')
    if pose=="stand":
        legs=leg(-24,-92,-28,-60,-30,-40,-1)+leg(24,-92,28,-60,30,-40,1); feet=G("translate(-36,-4)",sandal(-1))+G("translate(36,-4)",sandal(1))
    else:
        legs=leg(-26,-78+low,-112,-88+low,-96,-40,-1)+leg(26,-78+low,112,-88+low,96,-40,1)
        feet=G("translate(-102,-4)",sandal(-1))+G("translate(102,-4)",sandal(1))
    if pose=="likeR": ar=arm(-1,-48,-152,-96,-112,1,20); al=arm(1,48,-152,152,-168,1.45)
    elif pose=="roar": ar=arm(-1,-48,-152,-134,-192,1.1,10); al=arm(1,48,-152,134,-192,1.1,10)
    elif pose=="stand": ar=arm(-1,-48,-152,-86,-104,1,16); al=arm(1,48,-152,112,-176,1.1,14)
    else: ar=arm(-1,-48,-152,-146,-152); al=arm(1,48,-152,146,-152)
    body=ar+al+shirt()+(acc("khan") if "khan" in a else "")+G("rotate(%d 0 -160)"%(6 if pose=="likeR" else 0),head(face,a))
    return sh+legs+feet+G(f"translate(0,{low})",body)
