'use strict'
/* Browsers keep their own cryptography from pages on a home network, so this brings what proving who is there takes. */
const Crypt=(()=>{
  const K=[], H0=[]
  const frac=x=>(x-Math.floor(x))*2**32|0
  for(let n=2;K.length<64;n++){
    let prime=true
    for(let i=2;i*i<=n;i++) if(n%i===0){ prime=false; break }
    if(!prime) continue
    if(H0.length<8) H0.push(frac(Math.sqrt(n)))
    K.push(frac(Math.cbrt(n)))
  }
  const join=(...parts)=>{
    const out=new Uint8Array(parts.reduce((n,p)=>n+p.length,0))
    let at=0
    for(const p of parts){ out.set(p,at); at+=p.length }
    return out
  }
  function sha256(data){
    const size=(data.length+72>>6)<<6, all=new Uint8Array(size), view=new DataView(all.buffer)
    all.set(data)
    all[data.length]=128
    view.setUint32(size-8,Math.floor(data.length/2**29))
    view.setUint32(size-4,data.length<<3)
    const h=H0.slice(), w=new Int32Array(64), turn=(x,n)=>x>>>n|x<<32-n
    for(let at=0;at<size;at+=64){
      for(let i=0;i<64;i++) w[i]=i<16?view.getInt32(at+i*4):
        w[i-16]+(turn(w[i-15],7)^turn(w[i-15],18)^w[i-15]>>>3)+w[i-7]+(turn(w[i-2],17)^turn(w[i-2],19)^w[i-2]>>>10)
      let [a,b,c,d,e,f,g,z]=h
      for(let i=0;i<64;i++){
        const one=z+(turn(e,6)^turn(e,11)^turn(e,25))+(e&f^~e&g)+K[i]+w[i]|0
        const two=(turn(a,2)^turn(a,13)^turn(a,22))+(a&b^a&c^b&c)|0
        z=g; g=f; f=e; e=d+one|0; d=c; c=b; b=a; a=one+two|0
      }
      ;[a,b,c,d,e,f,g,z].forEach((x,i)=>h[i]=h[i]+x|0)
    }
    const out=new Uint8Array(32)
    h.forEach((x,i)=>new DataView(out.buffer).setInt32(i*4,x))
    return out
  }
  const bytes=text=>new TextEncoder().encode(text)
  const write=b=>btoa(String.fromCharCode(...b)).replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'')
  const read=t=>Uint8Array.from(atob(t.replace(/-/g,'+').replace(/_/g,'/')),c=>c.charCodeAt(0))
  function proof(key,...parts){
    const k=new Uint8Array(64)
    k.set(read(key))
    return write(sha256(join(k.map(x=>x^92),sha256(join(k.map(x=>x^54),bytes(parts.join('|')))))))
  }
  const random=n=>crypto.getRandomValues(new Uint8Array(n))
  return {sha256,join,bytes,write,read,proof,random,nonce:()=>write(random(24))}
})()
