// Driver, run inside Blockbench after blockbench_lib.js is evaluated as L. R = base_markings folder/, W = render folder/.
// Rebuilds every .bbmodel, exports the Java models and renders all previews (about 10 s).
(async(L,R,W)=>{
 const vis=k=>c=>{let p=c.parent,t=null;while(p&&p!=='root'){t=p.name;p=p.parent}return t==='base'||t===k};
 const P=await L.json(R+'tools/specs/props.json'),ids=Object.keys(P.models);await L.shut([...ids,'markings_catalog','showcase_cabin']);
 for(const id of ids){await L.build(id,'java_block',P.models[id].cubes,P.tex,R+'bbmodel/'+id+'.bbmodel',R+'export/'+id+'.json');
  const lo=[0,1,2].map(i=>Math.min(...Cube.all.map(c=>c.from[i]))/16),hi=[0,1,2].map(i=>Math.max(...Cube.all.map(c=>c.to[i]))/16),c=lo.map((v,i)=>(v+hi[i])/2),r=Math.max(hi[1]-lo[1],(hi[0]-lo[0])*1.1,(hi[2]-lo[2])*1.15,.75)*1.85;
  await L.render([{out:W+'p_'+id+'_a.png',eye:[c[0]+r*.45,c[1]+r*.4,c[2]+r*.95],look:c,fov:40,w:900,h:1000},{out:W+'p_'+id+'_b.png',eye:[c[0]-r*.6,c[1]+r*.35,c[2]-r*.9],look:c,fov:40,w:900,h:1000}],null,{plain:'#5b6470'});await L.shut([id])}
 const K=await L.json(R+'tools/specs/catalog.json');await L.build('markings_catalog','free',K.cubes,K.tex,R+'bbmodel/markings_catalog.bbmodel',null);
 await L.render([...new Set(K.rows.map(r=>r.cat))].map((c,i)=>{const q=K.rows.filter(r=>r.cat===c),h=q.length*50,cy=(-q[0].row*50+49-h/2)/16,cx=149/16;return {out:W+'cat_'+i+'.png',ortho:h/32,eye:[cx,cy,20],look:[cx,cy,0],w:1500,h:h*5}}),null,{plain:'#17181c',mip:false});await L.shut(['markings_catalog']);
 const J=await L.json(R+'tools/specs/scene.json'),A=await L.json(R+'tools/shots.json');await L.build('showcase_cabin','free',J.cubes,J.tex,null,null);let n=0;
 for(const k in A)n+=(await L.render(A[k].map(s=>({...s,out:W+s.n+'.png'})),J.light,{visible:c=>vis(k)(c)&&!(A[k][0].hide&&A[k][0].hide.every((v,i)=>v===c.from[i])&&c.name==='oak_planks'),fog:46})).length;
 for(const g of Group.all.slice())if(g.parent==='root'&&/^[DP]\d/.test(g.name))g.remove(false);          // distance-test groups stay out of the saved scene
 for(const c of Cube.all)c.visibility=vis('S1_discovery')(c);for(const g of Group.all){let t=g;while(t.parent!=='root')t=t.parent;g.visibility=t.name==='base'||t.name==='S1_discovery'}
 Canvas.updateAll();const f=R+'bbmodel/showcase_cabin.bbmodel';await L.write(f,Codecs.project.compile({compressed:false}));Project.save_path=f;Project.saved=true;
 return {props:ids.length,shots:n,cubes:Cube.all.length};
})
