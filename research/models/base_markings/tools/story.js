// Renders only the playthrough frames (P1..P10) from the scene spec. Same arguments as build.js.
(async(L,R,W)=>{const T='showcase_story',J=await L.json(R+'tools/specs/scene.json'),A=await L.json(R+'tools/story_shots.json');await L.shut([T]);
 const J2=J.cubes.filter(c=>/^(base|P\d+)(\/|$)/.test(c.g));await L.build(T,'free',J2,J.tex,null,null);let n=0;
 const top=c=>{let p=c.parent,t=null;while(p&&p!=='root'){t=p.name;p=p.parent}return t};
 for(const k in A){const h=A[k][0].hide;n+=(await L.render(A[k].map(s=>({...s,out:W+s.n+'.png'})),J.light,{visible:c=>{const t=top(c);return (t==='base'||t===k)&&!(h&&c.name==='oak_planks'&&h.every((v,i)=>v===c.from[i]))},fog:46})).length}
 await L.shut([T]);return {shots:n,cubes:J2.length}})
