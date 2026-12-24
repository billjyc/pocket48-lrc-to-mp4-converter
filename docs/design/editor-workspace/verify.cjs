const assert=require('node:assert/strict')
const {chromium}=require('playwright')
const {pathToFileURL}=require('node:url')
const path=require('node:path')
async function open(){
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||undefined})
  const page=await browser.newPage({viewport:{width:1280,height:942}})
  await page.goto(pathToFileURL(path.join(__dirname,'index.html')).href)
  return {browser,page}
}
open().then(async({page:p,browser:b})=>{
try{
  let errors=[]
  p.on('pageerror',e=>errors.push(e.message))
  const result=await p.evaluate(()=>{
    const fail=[], stats=[]
    let count=0
    function check(label){
      count++
      const panel=$('panel')
      let overflow=[]
      for(const id of ['body','sub','panel','transport','top']){
        const n=$(id)
        if(n.scrollHeight>n.clientHeight+1||id!=='sub'&&n.scrollWidth>n.clientWidth+1)overflow.push(id+':'+(n.scrollWidth-n.clientWidth)+','+(n.scrollHeight-n.clientHeight))
      }
      for(const b of document.querySelectorAll('#body button,#sub button,nav button')){
        const r=b.getBoundingClientRect(), a=panel.getBoundingClientRect()
        if(b.closest('#body')&&(r.bottom>a.bottom+.1||r.top<a.top))overflow.push('outside:'+b.innerText)
        if(b.offsetHeight<48||b.offsetWidth<48)overflow.push('target:'+b.innerText)
        if(b.scrollWidth>b.clientWidth+1)overflow.push('text:'+b.innerText)
      }
      if(overflow.length)fail.push([device,$('big').checked,tab,pages[tab],label,overflow])
      return [monitor.offsetLeft,monitor.offsetTop,monitor.clientWidth,monitor.clientHeight].join(',')
    }
    for(let d=0;d<3;d++)for(let x of [false,true]){
      device=d;$('big').checked=x
      let measures=new Set()
      for(let i=0;i<6;i++){
        select(i)
        for(let j=0;j<Math.max(subs[i].length,1);j++){
          page(j);measures.add(check('page'))
          if(i===0){for(let n of [0,3,2,1]){videoState(n);measures.add(check('video'+n))}}
          if(i===1){for(let n=1;n<=6;n++){setAI(n);measures.add(check('ai'+n))}setAI(0)}
          if(i===2){trial=1;draw();measures.add(check('trial'))}
          if(i===4&&j===1){ratioCandidate='9:16';draw();measures.add(check('ratio'))}
        }
      }
      stats.push([d,x,Array.from(measures)])
    }
    return {count,stats,fail}
  })
  console.log(JSON.stringify(result))
  assert.deepEqual(result.fail,[])
  for(const [d,large,snapshots] of result.stats){
    assert.equal(snapshots.length,1)
    assert.equal(Number(snapshots[0].split(',')[2]),[390,360,320][d])
  }
  await p.reload()
  const click=async (parent,label)=>p.locator(parent).getByRole('button',{name:label,exact:true}).first().click({timeout:1700})
  await click('nav','模板')
  await click('#body','竖屏晚霞')
  await click('#transport','全屏')
  assert(await p.evaluate(()=>full&&phone.clientWidth<phone.clientHeight&&!document.querySelector('.box')))
  await click('#transport','退出全屏')
  await click('#sub','取消')
  assert(await p.evaluate(()=>trial===null&&aspect()==='4:3'))
  await click('#body','横屏留白')
  await click('#transport','全屏')
  assert(await p.evaluate(()=>full&&phone.clientWidth>phone.clientHeight))
  await p.keyboard.press('Escape')
  await click('#body','应用模板')
  await click('#sub','＋ 保存模板')
  await click('#sheet','创建新模板')
  await p.locator('#name').fill('测试')
  await click('#sheet','保存')
  assert(await p.evaluate(()=>project.ratio==='16:9'&&library[0][0]==='测试'))
  await click('nav','样式')
  await click('#sub','字号')
  await p.locator('#body input').press('ArrowRight')
  await click('nav','模板')
  await click('#body','更新此模板')
  await click('#sheet','确认覆盖')
  assert(await p.evaluate(()=>library[0][1].size===27))
  await click('nav','画面')
  await click('#sub','视频布局')
  await click('#body','上半屏')
  let bbox=await p.locator('.box').boundingBox()
  await p.mouse.move(bbox.x+60,bbox.y+20);await p.mouse.down();await p.mouse.move(bbox.x+60,bbox.y+60,{steps:5});await p.mouse.up()
  assert(await p.evaluate(()=>project.video[1]>0))
  await click('#sub','比例')
  await click('#body','9:16')
  await click('#body','确认更改比例')
  assert(await p.evaluate(()=>project.ratio==='9:16'))
  await click('nav','AI')
  await click('#body','直播总结')
  const results=p.locator('#results')
  assert(await results.isVisible())
  assert.match(await results.innerText(),/防波堤/)
  assert.equal(await results.locator('.chapter').count(),3)
  await click('#results','定位到 16:03')
  assert(await p.evaluate(()=>pos===963&&!play&&tab===1))
  await click('#body','高光推荐')
  assert.match(await results.innerText(),/推荐理由/)
  assert.match(await results.innerText(),/语音摘录/)
  assert.match(await results.innerText(),/关联弹幕/)
  await click('#results','渔船归港')
  assert(await results.getByRole('button',{name:'已加入剪辑'}).isDisabled())
  await click('#results','落日余晖')
  await click('#results','预览片段')
  assert(await p.evaluate(()=>pos>=963&&endAt===987&&play))
  await click('#transport','暂停')
  await click('#body','高光推荐')
  assert.match(await results.innerText(),/16:27/)
  await click('#results','浪花拍岸')
  await click('#results','加入剪辑')
  assert(await p.evaluate(()=>tab===5&&clips.length===5))
  await click('#body','删除')
  await click('#sheet','撤销删除')
  assert(await p.evaluate(()=>clips.length===5))
  await click('nav','视频')
  await click('#body','移除视频')
  await click('#sheet','确认移除')
  await click('#body','下载直播回放')
  await click('#body','取消下载')
  assert(await p.evaluate(()=>material===0))
  await click('nav','AI')
  await click('#body','高光推荐')
  assert.match(await results.innerText(),/原片不可用/)
  await p.keyboard.press('Escape')
  assert(await results.isHidden())
  for(const [key,expected] of [['summary','内容概览'],['highlights','推荐理由']]){
    await p.goto(pathToFileURL(path.join(__dirname,key+'.html')).href)
    await results.waitFor({state:'visible',timeout:3000})
    assert((await results.innerText()).includes(expected))
  }
  const detailChecks=await p.evaluate(()=>{
    let total=0
    function fits(){
      total++
      if(results.scrollHeight>results.clientHeight+1||results.scrollWidth>results.clientWidth+1)throw Error('Detail overflow: '+[device,$('big').checked,resultView,chapterIndex,highlightIndex,readingPart])
    }
    for(let iDevice=0;iDevice<3;iDevice++)for(const large of [false,true]){
      device=iDevice
      $('big').checked=large;draw()
      summary()
      for(let i=0;i<3;i++){
        if(results.classList.contains('brief'))readChapter(i)
        if(!results.innerText.includes(chapters[i][3]))throw Error('missing chapter '+i)
        fits()
      }
      highlights()
      for(const [i,h] of highlightsData.entries()){
        readHighlight(i)
        for(const [j,text] of [h.reason,h.quote,h.chat[1][2]].entries()){
          if(results.classList.contains('brief'))readEvidence(j)
          if(!results.innerText.includes(text))throw Error('missing highlight evidence '+[i,j])
          fits()
        }
      }
    }
    return total
  })
  assert.equal(detailChecks,72)
  console.log(detailChecks,'AI detail checks passed')
  await p.goto(pathToFileURL(path.join(__dirname,'index.html')).href)
  await p.reload()
  await click('nav','模板')
  await click('#body','竖屏晚霞')
  await click('#body','横屏留白')
  assert(await p.evaluate(()=>project.ratio==='4:3'&&aspect()==='16:9'))
  await click('nav','样式')
  assert(await p.evaluate(()=>trial===null&&aspect()==='4:3'))
  await click('#sub','排版')
  await p.getByRole('slider',{name:'显示行数'}).press('ArrowRight')
  await click('nav','模板')
  await click('#body','更新此模板')
  await click('#sheet','返回')
  assert(await p.evaluate(()=>library[0][1].rows===4&&project.rows===5))
  await click('nav','AI')
  await click('#sub','模拟状态 ›')
  await click('#sheet','暂无高光')
  await click('#body','直播总结')
  assert(await results.isVisible())
  assert.match(await results.innerText(),/本次没有推荐高光/)
  assert.equal(await results.getByRole('button',{name:'加入剪辑'}).count(),0)
  await click('#results','返回工作台')
  for(const [width,height] of [[320,568],[360,640],[390,844]]){
    await p.setViewportSize({width,height})
    await p.reload()
    await p.waitForFunction(()=>phone.clientWidth===innerWidth)
    const raw=await p.locator('#monitor').boundingBox()
    for(const name of ['视频','AI','模板','样式','画面','剪辑']){
      await click('nav',name)
      assert.deepEqual(await p.locator('#monitor').boundingBox(),raw)
    }
  }
  assert.equal(errors.length,0)
  console.log('flows OK')
}finally{await b.close()}
}).catch(e=>{console.error(e);process.exit(1)})
