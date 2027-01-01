'use strict'
/* The page in a browser: what the phone app does for the remote there, done with the browser's own means. */
window.RemoteWeb=true
const Phone=(()=>{
  const KEEP='nuvio-remote', OPTIONS='nuvio-remote-options', VERSION=1
  const stored=name=>{ try { return JSON.parse(localStorage.getItem(name)) } catch { return null } }
  const store=(name,value)=>{ try { value?localStorage.setItem(name,JSON.stringify(value)):localStorage.removeItem(name) } catch {} }
  let me=stored(KEEP), ticket=null, name='', line=null, turn=0, joined=false, setup=false, code=null, retryTimer, heardAt=0, wantsHome=false

  /* What the QR code carries stays in the address's last part, which a browser never sends anywhere. */
  function fromAddress(){
    const [id,key,then]=location.hash.slice(1).split('.')
    if(!/^[\w-]{4,64}$/.test(id||'')||!/^[\w-]{32}$|^[\w-]{43}$/.test(key||'')) return
    ticket={id,key}
    wantsHome=then==='home'
  }
  const cleanAddress=()=>history.replaceState(null,'',location.pathname)
  const model=()=>{
    const a=navigator.userAgent
    return /iPhone/.test(a)?'iPhone':/iPad/.test(a)||/Macintosh/.test(a)&&navigator.maxTouchPoints>1?'iPad':/Android/.test(a)?/Mobile/.test(a)?'Android phone':'Android tablet':'Computer'
  }
  const event=(type,data={})=>update(type,data)

  function connect({loud=true}={}){
    const now=++turn
    clearTimeout(retryTimer)
    line?.close()
    joined=false
    code=null
    if(loud) event('connecting',{name})
    const ways=[me,ticket].filter(Boolean).filter((w,i,all)=>all.findIndex(x=>x.id===w.id&&x.key===w.key)===i)
    return new Promise(done=>talk(now,ways,done))
  }

  /* One connection. With nothing to show the TV it asks for the code. */
  function talk(now,ways,done){
    const way=ways[0], ws=new WebSocket(`ws://${location.host}/nuvio/link`)
    let pairing, key, typed='', nonce='', ended=false, timer
    line=ws
    const say=(t,fields={})=>{ if(ws.readyState===1) ws.send(JSON.stringify({t,...fields})) }
    const wait=(ms=8000)=>{ clearTimeout(timer); timer=setTimeout(()=>ws.close(),ms) }
    const current=()=>now===turn
    const end=(type,data)=>{ ended=true; clearTimeout(timer); ws.close(); if(current()) event(type,data); done(false) }
    wait()
    ws.onopen=()=>{
      if(!current()) return ws.close()
      if(way){
        nonce=Crypt.nonce()
        say('login',{v:VERSION,id:way.id,nonce})
      } else {
        // Made here and not before: a browser too old for it can still use the QR code.
        try { pairing=Pairing.start() } catch { return end('denied') }
        me={id:'web-'+Crypt.nonce().slice(0,20)}
        say('pair',{v:VERSION,id:me.id,name:model(),kind:'web',pub:pairing.pub})
      }
    }
    ws.onmessage=e=>{
      if(!current()) return ws.close()
      heardAt=Date.now()
      let m
      try { m=JSON.parse(e.data) } catch { return }
      switch(m.t){
        case 'challenge': {
          const both=nonce+'|'+m.nonce
          if(m.proof!==Crypt.proof(way.key,'tv',both)) return end('denied')
          say('proof',{proof:Crypt.proof(way.key,'remote',both)})
          say('open',{v:VERSION})
          break
        }
        case 'pairStart':
          key=pairing.key(m.pub)
          if(!key) return end('denied')
          clearTimeout(timer)
          name=m.name||name
          code=c=>{ typed=c; say('pairCode',{proof:Crypt.proof(key,'remote',c)}) }
          event('code',{name,wrong:false})
          break
        case 'pairNo':
          if(m.left>0) event('code',{name,wrong:true})
          else { me=null; end('exhausted') }
          break
        case 'pairOk':
          if(m.proof!==Crypt.proof(key,'tv',typed)) return end('denied')
          me={id:me.id,key}
          store(KEEP,me)
          code=null
          wait()
          say('open',{v:VERSION})
          break
        case 'denied':
          if(way&&!joined){
            // An older key of this browser, while a new code was just scanned.
            if(ways.length>1){ ended=true; clearTimeout(timer); ws.close(); return talk(now,ways.slice(1),done) }
            const scanned=!me?.key
            me=ticket=null
            store(KEEP,null)
            cleanAddress()
            return end(scanned?'expired':'removed')
          }
          if(joined){ me=ticket=null; store(KEEP,null); return end('removed') }
          me=null
          end('denied')
          break
        case 'state': {
          clearTimeout(timer)
          const first=!joined
          joined=true
          if(way) store(KEEP,me={id:way.id,key:way.key})
          name=m.name||name
          const s=m.sound||{}, share=s.muted?0:(s.level||0)/(s.max??100)
          if(first){
            ticket=null
            cleanAddress()
            // Asked for by the TV's own setup page.
            if(wantsHome){ wantsHome=false; wiz='ask' }
          }
          event('state',{...m,low:s.mode==='app'&&share<=.3})
          if(first) done(true)
          break
        }
        case 'webSetup': if(setup){ event('setup',{step:m.step}); if(!['wait','allow','code','wrong','work'].includes(m.step)) setup=false } break
        case 'webTv': event('tvKind',{fire:!!m.fire}); break
        case 'picture': if(![960,480,240].includes(m.px)) break
        // The same way as the rest.
        case 'notice': case 'can': case 'page': case 'field': case 'details': case 'pinned': event('message',m)
      }
    }
    ws.onclose=()=>{
      clearTimeout(timer)
      if(ended||!current()) return done(false)
      const had=joined
      joined=false
      line=null
      if(me&&!me.key) me=null
      if(setup&&had) setup=false, event('setup',{step:'away'})
      if(page!=='lost') event('lost',{name:name||'The TV'})
      done(false)
      again()
    }
    ws.onerror=()=>{}
  }
  /* The TV comes back when Nuvio One is opened on it, so it is tried quietly. */
  function again(){
    clearTimeout(retryTimer)
    if((me?.key||ticket)&&!document.hidden) retryTimer=setTimeout(()=>connect({loud:false}),3000)
  }
  setInterval(()=>{ if(joined&&line?.readyState===1) line.send('{"t":"ping"}') },10000)
  document.addEventListener('visibilitychange',()=>{
    if(document.hidden) return clearTimeout(retryTimer)
    // A browser lets the connection go while the page is away.
    if((me?.key||ticket)&&(!joined||Date.now()-heardAt>15000)&&!code) connect({loud:false})
  })

  async function setUp(undo){
    if(!joined||line?.readyState!==1) if(!me?.key||!await connect({loud:false})) return event('setup',{step:'away'})
    setup=true
    event('setup',{step:'wait'})
    line.send(JSON.stringify({t:'webSetup',undo:!!undo}))
  }

  function action(value){
    const m=JSON.parse(value)
    switch(m.t){
      case 'exit': case 'keyboard': break
      case 'paint': document.querySelector('meta[name=theme-color]').content=m.color; break
      case 'find': turn++; line?.close(); joined=false; event('hello',{name}); break
      case 'retry': connect(); break
      case 'disconnect':
        turn++
        clearTimeout(retryTimer)
        if(line?.readyState===1) line.send('{"t":"webBye"}')
        line?.close()
        me=ticket=null; joined=false
        store(KEEP,null)
        event('hello',{name})
        break
      case 'pin': code?.(m.value); break
      case 'buzz': navigator.vibrate?.(12); break
      case 'options': store(OPTIONS,m); break
      case 'setup': setUp(m.undo); break
      case 'setupCode': if(line?.readyState===1) line.send(JSON.stringify({t:'webSetupCode',code:m.code})); break
      case 'setupStop': setup=false; if(line?.readyState===1) line.send('{"t":"webSetupStop"}'); break
      default: if(joined&&line?.readyState===1) line.send(value)
    }
  }

  /* On an iPhone a page kept on the home screen starts without what the browser remembers, so its address brings the key along. */
  const keepAddress=on=>{ if(me?.key) on?history.replaceState(null,'','#'+me.id+'.'+me.key):cleanAddress() }

  async function start(){
    fromAddress()
    event('init',{options:stored(OPTIONS)||{},colors:[],scale:1})
    try { name=(await (await fetch('nuvio/hello')).json()).name||'' } catch {}
    if(me?.key||ticket) connect()
    else event('hello',{name})
  }
  return {action,start,keepAddress}
})()

let keepOn=/Android/.test(navigator.userAgent)?'Android':'iPhone'
function keepSheet(){
  Phone.keepAddress(true)
  const list=keepOn==='iPhone'?['Tap <b>Share</b> in Safari','Choose <b>Add to Home Screen</b>','Tap <b>Add</b>']:["Open the browser's menu, the three dots",'Choose <b>Add to home screen</b>','Tap <b>Add</b>']
  return `<div class="scrim" data-a="close"></div><section class="sheet" role="dialog" aria-modal="true"><div class="grab" data-a="close"></div><div class="sht"><h3>Keep it on your home screen</h3><p>${keepOn==='iPhone'?"Then it opens like an app, without the browser's bars.":'Then one tap opens it.'}</p></div><div class="shb"><div class="seg" style="justify-self:start">${['iPhone','Android'].map(x=>`<button data-web="${x}" aria-pressed="${keepOn===x}">${x}</button>`).join('')}</div><div class="wz">${steps(...list)}</div><p class="mut">It works while Nuvio One is open on the TV. If the TV's address changes, scan its QR code again.</p></div><div class="shf">${button('close','Done','pri')}</div></section>`
}
document.addEventListener('click',e=>{
  const pick=e.target.closest('[data-web]')
  if(pick){ keepOn=pick.dataset.web; draw() }
  // After the sheet closes the key goes out of the address again.
  setTimeout(()=>{ if(sheet!=='keep') Phone.keepAddress(false) })
})
