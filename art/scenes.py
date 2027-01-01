from kid import *; import random
W,H=1800,720; GY=560
def R(x,y,w,h,f,s="none",sw=0,r=0,x2=""): return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{f}" stroke="{s}" stroke-width="{sw}" {x2}/>'
def sky(a,b,i): return f'<defs><linearGradient id="k{i}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{a}"/><stop offset="1" stop-color="{b}"/></linearGradient></defs>'+R(0,0,W,H,f"url(#k{i})")
def puff(x,y,k,o=.9): return G(f"translate({x},{y}) scale({k})",f'<g opacity="{o}">'+E(0,0,60,26,"#fff")+E(-34,6,36,20,"#fff")+E(36,8,40,20,"#fff")+E(8,-16,34,24,"#fff")+'</g>')
L="#4A3320"
def pot(x,y,k,c="#C9643B"): return G(f"translate({x},{y}) scale({k})",P("M0,-40 C-50,-60 -60,-110 -50,-130 C-30,-110 -10,-80 0,-50 C-6,-100 6,-140 16,-156 C30,-120 22,-80 4,-48 C20,-80 50,-96 66,-96 C60,-66 30,-46 0,-40Z","#4FA35A",L,5)+P("M-34,-44 L34,-44 L26,0 L-26,0Z",c,L,5))
def tiles(c,l,d):
    s=R(0,GY,W,H-GY,c)+P(f"M0,{GY} H{W}","none",l,6)
    for y in(590,632,690): s+=P(f"M0,{y} H{W}","none",d,3)
    for i in range(-14,15): s+=P(f"M{900+i*84},{GY} L{900+i*150},{H}","none",d,3)
    return s
def yard():
    s=sky("#8FD6F2","#E4F6EE",1)+puff(260,90,1.2)+puff(1500,70,1.4)
    s+=P("M0,420 C200,330 380,380 560,350 C820,310 1000,360 1240,330 C1480,300 1640,350 1800,330 V560 H0Z","#A9D8A0")
    s+=R(300,170,1200,390,"#FBE3B4",L,6)+P("M250,176 L360,70 H1440 L1550,176Z","#D9573C",L,7)+"".join(P(f"M{380+i*80},78 L{300+i*95},170","none","#B8432D",4) for i in range(14))
    for x in(380,1180): s+=R(x,250,240,170,"#BFE3EE",L,7)+P(f"M{x+120},250 V420 M{x},335 H{x+240}","none",L,6)+R(x-14,420,268,18,"#C98B55",L,5)
    s+=R(740,230,320,330,"#8A4B2D",L,7)+R(760,250,135,310,"#F5D58A",L,4)+R(905,250,135,310,"#F5D58A",L,4)+"".join(P(f"M{x},290 h95 v90 h-95z M{x},410 h95 v110 h-95z","none","#C98B55",5) for x in(780,925))
    s+=P("M700,214 H1100","none","#D9573C",12)
    s+=R(0,400,300,160,"#F3C98B",L,6)+R(1500,400,300,160,"#F3C98B",L,6)+"".join(R(x,370,26,190,"#D89A5B",L,5) for x in(60,180,1590,1710))
    s+=pot(330,566,1.1)+pot(1470,566,1.1)+pot(690,562,.7,"#3E7FB8")+pot(1110,562,.7,"#3E7FB8")
    return s+tiles("#C4906A","#4A3320","#AB7853")
def alley():
    s=sky("#FFD9A0","#FFF0D2",2)+puff(900,80,1.3)
    cols=["#7FC4B8","#F4B860","#E98A78","#9CB7E4","#F2D479","#8FC587"]
    x=0
    for i,(w,h) in enumerate([(260,430),(230,360),(210,300),(200,270),(220,310),(230,370),(250,420),(200,390)]):
        s+=R(x,GY-h,w,h,cols[i%6],L,6)+P(f"M{x-8},{GY-h} H{x+w+8}","none",L,14)
        s+=R(x+w*.18,GY-h+50,w*.26,70,"#FFF3CF",L,5)+R(x+w*.56,GY-h+50,w*.26,70,"#BFE3EE",L,5)
        s+=(R(x+w*.3,GY-150,w*.4,150,"#8A5A3A",L,6)+C(x+w*.62,GY-72,5,"#FFD25E")) if i%2==0 else (R(x+20,GY-130,w-40,130,"#B9C2CC",L,6)+"".join(P(f"M{x+20},{GY-130+j*22} h{w-40}","none","#8C97A3",3) for j in range(1,6)))
        x+=w
    s+=P("M0,110 C300,190 600,150 900,170 C1200,190 1500,140 1800,100 M0,140 C400,210 700,190 900,200 C1200,214 1500,170 1800,140","none",L,4)
    for i,c in enumerate(["#F0483E","#fff","#2F6FE0","#FFD25E","#4FA35A"]): s+=P(f"M{620+i*120},{186+(i%2)*6} l16,-8 h34 l16,8 l12,26 l-16,8 v46 h-46 v-46 l-16,-8Z",c,L,5)
    s+=pot(540,566,.9)+pot(1250,566,.9,"#3E7FB8")
    s+=G("translate(350,560)",R(-30,-120,60,120,"#3D8E6A",L,6,8)+P("M-36,-120 h72","none",L,10))
    return s+tiles("#A9A39C","#4A3320","#938C85")
def market():
    random.seed(4)
    s=sky("#FFC58A","#FFF1CF",3)+C(900,170,84,"#FFE48A")+C(900,170,62,"#FFF3B8")+puff(380,90,1)+puff(1430,110,1.2)
    s+=P("M0,330 H220 V280 H420 V340 H640 V300 H820 V350 H1000 V300 H1200 V340 H1400 V270 H1600 V330 H1800 V560 H0Z","#F0B98A")
    for i,(x,c) in enumerate([(20,"#E5402F"),(380,"#2F9E77"),(1060,"#2F6FE0"),(1430,"#E58A1F")]):
        w=340
        s+=R(x+14,300,14,260,"#8A5A3A",L,5)+R(x+w-28,300,14,260,"#8A5A3A",L,5)
        s+=R(x+30,330,w-60,110,"#7A4A36",x2='opacity=".55"')
        n=8; 
        for j in range(n): s+=P(f"M{x+j*w/n},250 H{x+(j+1)*w/n} L{x+(j+1)*w/n},320 a{w/n/2},20 0 0 1 -{w/n},0Z",c if j%2==0 else "#FFF6E0",L,5)
        fr=["#F0483E","#FFB52E","#7CBF3F","#F58FA6"]
        for k in range(3):
            fx=x+45+k*88; col=random.choice(fr)
            s+="".join(C(fx+20*q+(10 if r else 0),432-r*17,13,col,L,3) for r in range(3) for q in range(4-r))
        s+=R(x+8,444,w-16,116,"#C98B55",L,6)+P(f"M{x+8},484 h{w-16} M{x+8},522 h{w-16}","none","#A66E3F",4)
    s+=P("M0,190 C300,250 600,230 900,240 C1200,230 1500,250 1800,190","none",L,4)+"".join(P(f"M{60+i*120},{206+22*math.sin(3.14*(60+i*120)/1800)+8:.0f} h44 l-22,40Z",["#F0483E","#FFD25E","#2F9E77","#2F6FE0"][i%4],L,4) for i in range(15))
    return s+tiles("#D2A679","#4A3320","#BA8C60")
def hill():
    s=sky("#7CC9EE","#FDF3D0",4)+C(1380,130,60,"#FFE48A")+puff(300,110,1.3)+puff(860,70,1)+puff(1620,190,1.1)
    s+=P("M0,330 C240,200 420,250 640,290 C900,190 1120,230 1320,290 C1520,220 1680,240 1800,280 V560 H0Z","#9CCFC0")
    s+=P("M500,400 C700,372 1100,372 1300,400 C1240,440 560,440 500,400Z","#6CBCE0","#fff",5)+P("M640,402 h90 M860,392 h120 M1060,408 h80","none","#fff",5)
    s+=P("M0,430 C260,360 440,400 620,440 C900,410 1180,440 1260,430 C1480,370 1640,390 1800,420 V560 H0Z","#7DBB6A")
    def pine(x,y,k): return G(f"translate({x},{y}) scale({k})",R(-9,-50,18,50,"#8A5A3A",L,5)+P("M0,-250 L46,-170 H24 L66,-105 H36 L82,-40 H-82 L-36,-105 H-66 L-24,-170 H-46Z","#3B8C5A",L,6)+P("M-8,-216 L-22,-186 M-16,-150 L-38,-118 M-24,-86 L-52,-56","none","#64B37A",6))
    for x,k in((60,1.3),(190,1),(330,1.25),(460,.85),(1330,.85),(1460,1.2),(1600,1),(1740,1.35)): s+=pine(x,562,k)
    for x in(590,690,1120,1220): s+=G(f"translate({x},560)","".join(P("M0,0 C-4,-20 0,-34 2,-44","none","#4FA35A",5) for _ in"1")+"".join(C(2+12*math.cos(a),-48+12*math.sin(a),8,"#FFC93C",L,3) for a in[i*1.257 for i in range(5)])+C(2,-48,7,"#E5762F",L,3))
    s+=R(0,GY,W,H-GY,"#C8683E")+P(f"M0,{GY} H{W}","none",L,6)+P(f"M0,{GY+3} C60,{GY+22} 100,{GY+4} 160,{GY+18} C260,{GY+4} 340,{GY+24} 460,{GY+12} C640,{GY+24} 800,{GY+8} 960,{GY+20} C1140,{GY+6} 1300,{GY+24} 1480,{GY+10} C1600,{GY+24} 1700,{GY+8} 1800,{GY+18} V{GY} H0Z","#7DBB6A")
    random.seed(2); return s+"".join(E(random.randint(20,1780),random.randint(610,705),random.randint(10,26),6,"#AE5530") for _ in range(26))
SC={"bg1":yard,"bg2":alley,"bg3":market,"bg4":hill}
