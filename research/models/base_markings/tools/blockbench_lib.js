// Runs inside Blockbench (execute_script). Builds projects from JSON specs and renders the LIVE cube meshes
// with Minecraft lighting rules. Loaded with new Function('return '+src)().
({
 T(f,ms=15000){return new Promise((r,j)=>{setTimeout(()=>j(new Error('timeout')),ms);try{f(r)}catch(e){j(e)}})},
 async json(p){const f=await this.T(r=>Blockbench.read([p],{readtype:'text'},r));return JSON.parse(f[0].content)},
 write(p,c,t='text'){return this.T(r=>Blockbench.writeFile(p,{content:c,savetype:t},r))},
 async texture(url,name){ // data URL: no resource-pack dialog, and the .bbmodel stays self-contained
  const t=new Texture({name:name.split('/').pop()+'.png'});t.path='';t.folder='';t.namespace='';t.fromDataURL(url);t.add(false);
  if(!(t.img.complete&&t.img.naturalWidth))await new Promise((r,j)=>{t.img.addEventListener('load',r);t.img.addEventListener('error',j)});
  t.width=t.img.naturalWidth;t.height=t.img.naturalHeight;
  t.folder='block/base_markings'+(name.includes('/')?'/'+name.slice(0,name.lastIndexOf('/')):'');t.namespace='crossed_nomad';
  if(Format.per_texture_uv_size){t.uv_width=t.width;t.uv_height=t.height}
  return t;},
 // cubes: [{name,f,t,tex,faces:{dir:[u1,v1,u2,v2] in texels},rot:{axis,angle,origin},g:group}] ; urls{name:dataURL}
 async build(name,format,cubes,urls,save,exp){
  newProject(Formats[format]); Project.name=name; Project.texture_width=16;Project.texture_height=16;
  if(format=='java_block'&&'java_block_version' in Project) Project.java_block_version='1.9.0';
  const tx={}; for(const n of new Set(cubes.flatMap(c=>[c.tex,...Object.values(c.faces).map(q=>q[4]).filter(Boolean)]))) tx[n]=await this.texture(urls[n],n);
  const gr={}; const grp=p=>{if(!p)return 'root';if(gr[p])return gr[p];const k=p.lastIndexOf('/');return gr[p]=new Group({name:p.slice(k+1)}).init().addTo(k<0?'root':grp(p.slice(0,k)))};
  for(const c of cubes){
   const cu=new Cube({name:c.name,from:c.f,to:c.t,autouv:0,box_uv:false,origin:c.rot?c.rot.origin:[8,8,8]});
   if(c.rot){const r=[0,0,0];r['xyz'.indexOf(c.rot.axis)]=c.rot.angle;cu.rotation=r}
   for(const d of ['north','south','east','west','up','down']){const q=c.faces[d],fa=cu.faces[d];
    if(!q){fa.texture=null;if(format!='java_block')fa.enabled=false;fa.uv=[0,0,0,0];continue}
    const t=tx[q[4]||c.tex],u=t.getUVWidth?t.getUVWidth()/t.width:16/t.width,v=t.getUVHeight?t.getUVHeight()/t.height:16/t.height;
    fa.uv=[q[0]*u,q[1]*v,q[2]*u,q[3]*v];fa.texture=t.uuid;if(q[5])fa.rotation=q[5]}
   cu.addTo(grp(c.g)).init();}
  Canvas.updateAll();
  if(exp) await this.write(exp,Codecs.java_block.compile());
  if(save){await this.write(save,Codecs.project.compile({compressed:false}));Project.save_path=save;Project.saved=true}
  return {cubes:Cube.all.length,tex:Texture.all.length}},
 job(f,flag){window.__cm={s:'running'};const done=x=>{window.__cm=x;return this.write(flag,JSON.stringify(x))};f().then(r=>done({s:'done',r}),e=>done({s:'error',e:String(e&&e.stack||e).slice(0,600)}));return 'started'},
 async shut(names){for(const p of ModelProject.all.slice())if(names.includes(p.name)){p.saved=true;await p.close(true)}},
 // ---- renderer
 collect(visible){ // -> [{tex,geo}] from Blockbench's own meshes
  const order=Canvas.face_order||['east','west','up','down','south','north'],B={};scene.updateMatrixWorld(true);
  const v=new THREE.Vector3(),n=new THREE.Vector3(),nm=new THREE.Matrix3();
  for(const c of Cube.all){ if(!c.visibility||!c.mesh||(visible&&!visible(c)))continue;
   const g=c.mesh.geometry,P=g.attributes.position,U=g.attributes.uv,N=g.attributes.normal;nm.getNormalMatrix(c.mesh.matrixWorld);
   const flat=/^(prop|deco)_/.test(c.name)?1:0;
   order.forEach((d,k)=>{const f=c.faces[d];if(!f||f.texture===null||f.enabled===false)return;const t=f.getTexture();if(!t)return;
    const b=B[t.uuid]||(B[t.uuid]={t,p:[],u:[],n:[],w:[]});
    for(const i of [0,2,1,2,3,1]){const q=k*4+i;v.fromBufferAttribute(P,q).applyMatrix4(c.mesh.matrixWorld);n.fromBufferAttribute(N,q).applyMatrix3(nm).normalize();
     b.p.push(v.x,v.y,v.z);b.n.push(n.x,n.y,n.z);b.u.push(U.getX(q),U.getY(q));b.w.push(flat)}})}
  return Object.values(B)},
 // shots:[{out,eye,look,fov,w,h,night}] ; light:{min,size,data(b64 rgba)}|null ; block units; offset added to model units
 async render(shots,light,o={}){
  const R=new THREE.WebGLRenderer({antialias:true,preserveDrawingBuffer:true}),S=new THREE.Scene(),ms=[],off=o.offset||(Format.id=='java_block'?[8,0,8]:[0,0,0]);
  let LT=null;if(light){const s=atob(light.data),a=new Uint8Array(s.length);for(let i=0;i<s.length;i++)a[i]=s.charCodeAt(i);
   LT=new THREE.DataTexture3D(a,...light.size);LT.format=THREE.RGBAFormat;LT.minFilter=LT.magFilter=THREE.LinearFilter;LT.unpackAlignment=1;LT.needsUpdate=true}
  const G={sky:{value:1},hz:{value:new THREE.Vector3()},zen:{value:new THREE.Vector3()},fog:{value:o.fog||60},L:{value:LT},hasL:{value:LT?1:0},mn:{value:new THREE.Vector3(...(light?light.min:[0,0,0]))},sz:{value:new THREE.Vector3(...(light?light.size:[1,1,1]))},night:{value:0},cam:{value:new THREE.Vector3()}};
  for(const b of this.collect(o.visible)){const g=new THREE.BufferGeometry();g.setAttribute('position',new THREE.Float32BufferAttribute(b.p,3));g.setAttribute('normal',new THREE.Float32BufferAttribute(b.n,3));g.setAttribute('uv',new THREE.Float32BufferAttribute(b.u,2));g.setAttribute('fl',new THREE.Float32BufferAttribute(b.w,1));
   const t=new THREE.Texture(b.t.img);t.magFilter=THREE.NearestFilter;t.minFilter=o.mip===false?THREE.NearestFilter:THREE.NearestMipmapLinearFilter;t.wrapS=t.wrapT=THREE.RepeatWrapping;t.needsUpdate=true;
   const emis=/^(lantern|torch)\.png$/.test(b.t.name)?1:0;
   const m=new THREE.ShaderMaterial({glslVersion:THREE.GLSL3,side:THREE.DoubleSide,uniforms:{...G,map:{value:t},em:{value:emis}},
    vertexShader:`in float fl;out vec2 vu;out vec3 vp,vn;out float vf;void main(){vu=uv;vf=fl;vn=normal;vp=(position+vec3(${off.map(x=>x.toFixed(3)).join(',')}))/16.;gl_Position=projectionMatrix*viewMatrix*vec4(vp,1.);}`,
    fragmentShader:`precision highp float;precision highp sampler3D;in vec2 vu;in vec3 vp,vn;in float vf;out vec4 C;uniform sampler2D map;uniform sampler3D L;uniform vec3 mn,sz,hz,zen,cam;uniform float sky,hasL,fog,night,em;
    float br(float l){return l/(4.-3.*l);}
    void main(){vec4 c=texture(map,vu);if(c.a<.5)discard;vec3 n=normalize(vn);if(!gl_FrontFacing)n=-n;vec3 a=n*n;
     float sh=a.y*(n.y>0.?1.:.5)+a.z*.8+a.x*.6;vec4 l=vec4(1.,0.,1.,1.);
     if(hasL>.5){l=texture(L,(vp+n*(vf>.5?.15:.5)-mn)/sz);if(vf>.5)l.b=1.;}
     float s=br(l.r)*sky,b=br(l.g);vec3 q=vec3(s)*mix(vec3(1.),vec3(.62,.72,1.),night)+vec3(b,b*((b*.6+.4)*.6+.4),b*(b*b*.6+.4))*1.25;
     q=clamp(mix(q,vec3(.75),.035),0.,1.);vec3 inv=1.-q;q=mix(q,1.-inv*inv*inv*inv,mix(.35,.12,night));q=max(q,vec3(em));
     float ao=mix(.42,1.,l.b);vec3 k=c.rgb*q*mix(sh,1.,em)*mix(ao,1.,em);
     float d=length(vp-cam);float f=smoothstep(fog*.55,fog,d);C=vec4(mix(k,hz,f),1.);}`});
   const me=new THREE.Mesh(g,m);me.frustumCulled=false;S.add(me);ms.push([g,m,t])}
  const skyM=new THREE.ShaderMaterial({glslVersion:THREE.GLSL3,side:THREE.BackSide,depthWrite:false,uniforms:G,vertexShader:`out vec3 d;void main(){d=position;gl_Position=projectionMatrix*viewMatrix*vec4(position+cameraPosition,1.);}`,
   fragmentShader:`precision highp float;in vec3 d;out vec4 C;uniform vec3 hz,zen;uniform float night;void main(){vec3 n=normalize(d);vec3 c=mix(hz,zen,smoothstep(-.02,.45,n.y));if(night>.5){vec3 q=floor(n*150.);float h=fract(sin(dot(q,vec3(12.9,78.2,37.7)))*43758.5);if(h>.9988&&n.y>.05)c+=.45;vec3 m=normalize(vec3(-.55,.5,-.6));vec3 u=normalize(cross(m,vec3(0,1,0))),w=cross(u,m);vec2 p=vec2(dot(n,u),dot(n,w));if(dot(n,m)>0.&&max(abs(p.x),abs(p.y))<.045)c=vec3(.82,.86,.92);}C=vec4(c,1.);}`});
  const sk=new THREE.Mesh(new THREE.SphereGeometry(50,24,16),skyM);sk.renderOrder=-1;sk.frustumCulled=false;if(!o.plain)S.add(sk);
  const res=[];
  for(const s of shots){const w=s.w||1600,h=s.h||900;R.setPixelRatio(1);R.setSize(w,h,false);
   const cam=s.ortho?new THREE.OrthographicCamera(-s.ortho*w/h,s.ortho*w/h,s.ortho,-s.ortho,.05,200):new THREE.PerspectiveCamera(s.fov||70,w/h,.05,200);cam.position.set(...s.eye);cam.lookAt(...s.look);cam.updateMatrixWorld();
   G.cam.value.set(...s.eye);G.night.value=s.night?1:0;G.sky.value=s.night?.2:1;G.hz.value.set(...(s.night?[.035,.045,.08]:[.72,.80,.90]));G.zen.value.set(...(s.night?[.012,.016,.035]:[.45,.62,.92]));
   if(o.plain)R.setClearColor(new THREE.Color(o.plain),1);R.render(S,cam);await this.write(s.out,R.domElement.toDataURL('image/png'),'image');res.push(s.out.split('/').pop())}
  ms.flat().forEach(x=>x.dispose());R.dispose();R.forceContextLoss&&R.forceContextLoss();return res},
})
