'use strict'
/* Agreeing on a key with the TV when the page was opened by its address. The code on the TV proves both ends are in the room. */
const Pairing=(()=>{
  const big=h=>BigInt('0x'+h)
  const P=big('ffffffff00000001000000000000000000000000ffffffffffffffffffffffff')
  const N=big('ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551')
  const B=big('5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b')
  const G=[big('6b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a13945d898c296'),big('4fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5')]
  /* What comes before the 64 bytes of the point in the form the TV uses. */
  const HEAD=[0x30,0x59,0x30,0x13,6,7,0x2a,0x86,0x48,0xce,0x3d,2,1,6,8,0x2a,0x86,0x48,0xce,0x3d,3,1,7,3,0x42,0,4]
  const mod=x=>(x%=P)<0n?x+P:x
  function inverse(a){
    let [x,y,u,v]=[mod(a),P,1n,0n]
    while(x>1n){ const q=y/x; [x,y,u,v]=[y-q*x,x,v-q*u,u] }
    return mod(u)
  }
  const twice=([x,y,z])=>{
    if(!z) return [0n,1n,0n]
    const zz=mod(z*z), yy=mod(y*y), s=mod(4n*x*yy), m=mod(3n*(x-zz)*(x+zz)), a=mod(m*m-2n*s)
    return [a,mod(m*(s-a)-8n*yy*yy),mod(2n*y*z)]
  }
  function add(p,q){
    if(!p[2]) return q
    if(!q[2]) return p
    const a=mod(p[2]*p[2]), b=mod(q[2]*q[2]), u=mod(p[0]*b), h=mod(q[0]*a-u), s=mod(p[1]*b*q[2]), r=mod(q[1]*a*p[2]-s)
    if(!h) return r?[0n,1n,0n]:twice(p)
    const hh=mod(h*h), hhh=mod(h*hh), v=mod(u*hh), x=mod(r*r-hhh-2n*v)
    return [x,mod(r*(v-x)-s*hhh),mod(h*p[2]*q[2])]
  }
  function times([x,y],n){
    let out=[0n,1n,0n]
    for(let i=255n;i>=0n;i--){ out=twice(out); if(n>>i&1n) out=add(out,[x,y,1n]) }
    const i=inverse(out[2]), ii=mod(i*i)
    return [mod(out[0]*ii),mod(out[1]*ii*i)]
  }
  const number=b=>big([...b].map(x=>x.toString(16).padStart(2,'0')).join(''))
  const digits=n=>Uint8Array.from(n.toString(16).padStart(64,'0').match(/../g),x=>parseInt(x,16))
  function start(){
    const mine=number(Crypt.random(32))%(N-1n)+1n, point=times(G,mine)
    const pub=Crypt.write(Crypt.join(HEAD,digits(point[0]),digits(point[1])))
    return {pub,
      /* Null when the TV's half isn't a point on the curve. */
      key(theirs){
        const b=Crypt.read(theirs)
        if(b.length!==91||HEAD.some((x,i)=>b[i]!==x)) return null
        const x=number(b.slice(27,59)), y=number(b.slice(59))
        if(x>=P||y>=P||mod(y*y-(x*x*x-3n*x+B))) return null
        return Crypt.write(Crypt.sha256(Crypt.join(Crypt.bytes('nuvio-one-link'),digits(times([x,y],mine)[0]),Crypt.read(pub),b)))
      }}
  }
  return {start}
})()
