import numpy as np,subprocess,random
SR=32000; D="/home/claude/nhoc/game/app/src/main/assets/snd/"
def t(n): return np.arange(int(n*SR))/SR
def f(m): return 440*2**((m-69)/12)
def save(x,n,q=3):
    x=np.asarray(x,float); x=x/max(1e-6,np.abs(x).max())*.85
    subprocess.run(["ffmpeg","-v","error","-y","-f","s16le","-ar",str(SR),"-ac","1","-i","-","-c:a","libvorbis","-q:a",str(q),D+n+".ogg"],input=(x*32767).astype("<i2").tobytes(),check=True)
def mar(m,d=.5,v=1): x=t(d); w=f(m); return v*(np.sin(2*np.pi*w*x)*np.exp(-x*7)+.35*np.sin(2*np.pi*w*3.93*x)*np.exp(-x*22)+.15*np.sin(2*np.pi*w*2*x)*np.exp(-x*9))
def plk(m,d=.6,v=1):
    x=t(d); w=f(m); return v*sum(np.sin(2*np.pi*w*k*x)/k**1.3*np.exp(-x*(4+2.2*k)) for k in range(1,7))*.7
def bas(m,d=.35,v=1): x=t(d); w=f(m); return v*(np.sin(2*np.pi*w*x)+.3*np.sin(4*np.pi*w*x))*np.exp(-x*5)*np.minimum(1,x*200)
def kick(v=1): x=t(.22); return v*np.sin(2*np.pi*(45*x+14*(1-np.exp(-x*30))))*np.exp(-x*16)
rng=np.random.default_rng(1)
def shk(v=1): x=t(.07); n=rng.standard_normal(len(x)); n=np.diff(n,prepend=0); return v*n*np.exp(-x*60)*.3
def wood(v=1): x=t(.09); return v*np.sin(2*np.pi*980*x)*np.exp(-x*55)
def song(name,bpm,root,seed,boss=False,inst=mar):
    r=random.Random(seed); b=60/bpm; bars=16; N=int(bars*4*b*SR); o=np.zeros(N)
    def put(x,at):
        i=int(at*b*SR)%N; x=x[:N]; e=i+len(x)
        if e<=N: o[i:e]+=x
        else: o[i:]+=x[:N-i]; o[:e-N]+=x[N-i:]
    sc=[0,3,5,7,10] if boss else [0,2,4,7,9]
    def phrase():
        p=[]; k=r.randint(3,7); at=0
        while at<8:
            d=r.choice([.5,.5,1,1,1.5] if not boss else [.5,.5,.5,1]); 
            if r.random()>.12: p.append((at,k))
            k=max(0,min(11,k+r.choice([-2,-1,-1,1,1,2]))); at+=d
        return p
    A,B,C2=phrase(),phrase(),phrase(); ch=[0,5,7,0] if not boss else [0,0,5,3]
    form=[A,B,A,C2,A,B,A,A]
    for s,ph in enumerate(form):
        for at,k in ph:
            put(inst(root+12+sc[k%5]+12*(k//5),.7,.8),s*8+at)
            if s>=4 and at%1==0: put(plk(root+sc[(k+2)%5]+12*((k+2)//5),.5,.28),s*8+at)
    for bar in range(bars):
        c=ch[(bar//2)%4 if not boss else bar%4]
        for i in ([0,1.5,2,3] if not boss else [0,.5,1,1.5,2,2.5,3,3.5]): put(bas(root-12+c+(7 if i in(1.5,3) and not boss else 0),.4,.75),bar*4+i)
        for i in (0,2): put(kick(.9),bar*4+i)
        for i in range(8): put(shk(.9 if i%2 else .5),bar*4+i/2)
        put(wood(.28),bar*4+1); put(wood(.28),bar*4+3)
        if bar%4==3: put(wood(.3),bar*4+3.5); put(wood(.34),bar*4+3.75)
    save(np.tanh(o*.55),name,2)
song("m_menu",104,60,11,inst=plk); song("m_1",120,60,5); song("m_2",126,62,23,inst=plk); song("m_3",132,64,8); song("m_4",124,57,31,inst=plk); song("m_boss",146,57,17,True)
def sweep(a,b,d,sh=1,dec=8): x=t(d); w=a+(b-a)*(x/d)**sh; return np.sin(2*np.pi*np.cumsum(w)/SR)*np.exp(-x*dec)*np.minimum(1,x*300)
def cat(*p): return np.concatenate(p)
def add(*p):
    n=max(len(x)+int(a*SR) for x,a in p); o=np.zeros(n)
    for x,a in p: i=int(a*SR); o[i:i+len(x)]+=x
    return o
save(add((sweep(420,980,.12,1,10),0),(mar(84,.3,.5),.05)),"like")
save(add((mar(79,.3),0),(mar(83,.3),.06),(mar(86,.35),.12),(mar(91,.5),.18)),"perfect")
save(sweep(260,170,.16,1,14),"miss")
x=t(.5); save(add((kick(1.4),0),(rng.standard_normal(len(x))*np.exp(-x*14)*.35,0),(sweep(150,40,.5,.5,6),0)),"stomp")
x=t(.25); save(add((kick(1),0),(sweep(300,120,.25,1,10)*.8,0)),"block")
x=t(1.15); ph=np.cumsum(95+55*np.sin(np.pi*x/1.15)+9*np.sin(2*np.pi*23*x))/SR
save(np.tanh(3*sum(np.sin(2*np.pi*ph*k)*a for k,a in((1,1),(2,.8),(3,.9),(4,.5),(5,.6),(7,.35))))*np.minimum(1,x*18)*np.minimum(1,(1.15-x)*6)*(.8+.2*np.sin(2*np.pi*28*x)),"roar")
save(add(*[(sweep(620+70*(i%2)+30*i,520+30*i,.1,1,12),i*.11) for i in range(5)]),"giggle")
save(add((sweep(440,200,.35,.7,5),0),(sweep(330,140,.4,.7,5)*.6,.05)),"hurt")
save(add(*[(mar(m,.6),i*.12) for i,m in enumerate((72,76,79,84,79,84,88))]),"win")
save(add(*[(plk(m,.8),i*.22) for i,m in enumerate((72,69,67,64))]),"lose")
save(mar(76,.18),"tap"); save(add((mar(88,.3),0),(mar(95,.4),.05)),"star")
x=t(.9); save(np.tanh(2*np.sin(2*np.pi*np.cumsum(70+60*x+12*np.sign(np.sin(2*np.pi*16*x)))/SR))*np.minimum(1,x*10)*.8,"rev")
save(add(*[(mar(m,.5),i*.07) for i,m in enumerate((67,72,76,79,84))]),"ready")
