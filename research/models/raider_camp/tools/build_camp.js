// node build_camp.js camp.json out.bbmodel previewDir : builds the project inside the real Blockbench web app and photographs it.
const {chromium}=require('playwright'),fs=require('fs'),path=require('path');
const [,,spec,out,dir,scale='1']=process.argv,k=+scale;
(async()=>{
 const b=await chromium.launch({args:['--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']}),p=await b.newPage({viewport:{width:1500,height:900}});
 p.on('pageerror',e=>console.log('PAGE',e.message.slice(0,200)));
 await p.exposeFunction('__save',(f,c,t)=>{fs.writeFileSync(f,t==='image'?Buffer.from(c.split(',')[1],'base64'):c)});
 await p.goto('https://web.blockbench.net/',{waitUntil:'load',timeout:60000});await p.waitForFunction(()=>window.Codecs&&Codecs.project&&window.Formats&&Formats.free);
 const lib=fs.readFileSync(path.join(__dirname,'../../base_markings/tools/blockbench_lib.js'),'utf8').replace(/^(\/\/.*\n)+/,'');
 const r=await p.evaluate(async({lib,J,out,dir,k})=>{
  const L=Function('return '+lib)();L.write=(f,c,t='text')=>window.__save(f,c,t);
  newProject(Formats.free);Project.name='raider_camp';Project.texture_width=Project.texture_height=16;
  const tx={};for(const n in J.tex){tx[n]=await L.texture(J.tex[n],n);tx[n].folder='block/raider_camp'}
  const gr={},grp=q=>{if(gr[q])return gr[q];const i=q.lastIndexOf('/'),s=J.groups[q]||{};return gr[q]=new Group({name:q.slice(i+1),origin:s.o||[0,0,0],rotation:s.rot||[0,0,0]}).init().addTo(i<0?'root':grp(q.slice(0,i)))};
  for(const c of J.cubes){const cu=new Cube({name:c.name,from:c.f,to:c.t,autouv:0,box_uv:false,origin:c.o,rotation:c.rot});
   for(const d in cu.faces){const q=c.faces[d],f=cu.faces[d];if(!q){f.texture=null;f.enabled=false;continue}f.uv=q.slice(0,4);f.texture=tx[q[4]].uuid;f.rotation=q[5]||0}
   cu.addTo(grp(c.g)).init()}
  Canvas.updateAll();await L.write(out,Codecs.project.compile({compressed:false}));
  // fire light for the night shots, block units
  const n=[20,12,20],mn=[-10,-1,-10],a=new Uint8Array(n[0]*n[1]*n[2]*4);let i=0;
  for(let z=0;z<n[2];z++)for(let y=0;y<n[1];y++)for(let x=0;x<n[0];x++){const d=Math.hypot(x+mn[0]+.5,y+mn[1]+.5-1,z+mn[2]+.5-.6);a[i++]=255;a[i++]=Math.min(255,Math.max(0,255*(17-d*.8)/15));a[i++]=255;a[i++]=255}
  let s='';for(const v of a)s+=String.fromCharCode(v);const light={data:btoa(s),size:n,min:mn};
  const S=(o,eye,look,fov,night)=>({out:dir+'/'+o+'.png',eye,look,fov,night,w:1600*k,h:900*k});
  await L.render([S('1_overview_day',[11.5,11,18],[.2,2.5,-.4],44),S('2_entrance_day',[.6,1.7,14],[-.4,3.1,0],66),S('4_planning_board',[-1.7,2.1,5],[-4.1,2,2.1],50),S('5_shelter',[2.2,2.4,5.2],[4.9,1.6,-1.4],58),S('6_behind',[-13,10.5,-17],[0,2.6,0],45),S('9_cross_close',[.4,5.2,1.2],[1.9,4.2,-4.3],50),S('10_tower_side',[.5,6.5,1.5],[-3.4,4.8,-3.1],52),S('7_tower_view',[-1.5,7.3,-.95],[1.2,0,3.4],74)],null,{fog:90});
  await L.render([S('3_entrance_night',[.6,1.7,14],[-.4,3.1,0],66,true),S('8_overview_night',[11.5,11,18],[.2,2.5,-.4],44,true)],light,{fog:90});
  return {cubes:Cube.all.length,groups:Group.all.length,textures:Texture.all.length,v:Blockbench.version}},{lib,J:JSON.parse(fs.readFileSync(spec)),out,dir,k});
 // reopen the saved file in the editor itself
 const re=await p.evaluate(async t=>{for(const q of ModelProject.all.slice()){q.saved=true;await q.close(true)}Codecs.project.load(JSON.parse(t),{path:'raider_camp.bbmodel',name:'raider_camp.bbmodel'});await new Promise(r=>setTimeout(r,2500));
  const bad=Cube.all.filter(c=>Object.values(c.faces).some(f=>f.enabled!==false&&f.texture&&!f.getTexture())).length;Preview.selected.loadAnglePreset({position:[210,190,300],target:[0,30,-10],projection:'perspective'});await new Promise(r=>setTimeout(r,800));return {reopened:Cube.all.length,missing:bad,format:Format.id}},fs.readFileSync(out,'utf8'));
 await p.screenshot({path:dir+'/0_in_blockbench.png'});console.log(JSON.stringify({...r,...re}));await b.close()
})().catch(e=>{console.log(String(e).slice(0,900));process.exit(1)})
