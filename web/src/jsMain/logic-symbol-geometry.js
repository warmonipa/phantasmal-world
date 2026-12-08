import * as T from 'three';

// Reference dimensions are 120 units; scale them to 20 world units and center at y=12.
export function createSymbolGeometry(symbol) {
const C={blue:0x6FB7E8,cyan:0x5FD8E8,green:0x6FDDB0,amber:0xE8B85A,yel:0xE8D25A,purple:0xB89AE0,orange:0xE8885A,teal:0x5FD8C0,grey:0xC8C8C8,unk:0xA8A8A8,warp:0x8FA8F0};
const buckets = {};
function seg(a,b,c,r=1,o=.75) {
 const p=new T.Vector3(...a), q=new T.Vector3(...b), len=p.distanceTo(q);
 if(len<.001)return null;
 const geometry=new T.CylinderGeometry(r,r,len,8).toNonIndexed();
 geometry.applyQuaternion(new T.Quaternion().setFromUnitVectors(new T.Vector3(0,1,0),q.clone().sub(p).normalize()));
 geometry.translate((p.x+q.x)/2,(p.y+q.y)/2,(p.z+q.z)/2);
 const key=c+':'+o; if(!buckets[key]) buckets[key]={color:c,opacity:o,positions:[]};
 const arr=geometry.attributes.position.array; for(let i=0;i<arr.length;i+=3) buckets[key].positions.push(arr[i]/6,arr[i+1]/6+12,arr[i+2]/6);
 geometry.dispose(); return null;
}
function line(g,pts,c,z,closed,r,o){const P=pts.map(p=>[p[0]-60,p[1]-60,z]);if(closed)P.push(P[0]);for(let i=0;i<P.length-1;i++)seg(P[i],P[i+1],c,r,o);}
function L(g,pts,c,{d=12,closed=true}={}){line(g,pts,c,d/2,closed,1,.8);if(d>.5){line(g,pts,c,-d/2,closed,.8,.3);pts.forEach(p=>seg([p[0]-60,p[1]-60,d/2],[p[0]-60,p[1]-60,-d/2],c,.6,.35));}}
const arc=(cx,cy,r,a0,a1,n=12)=>Array.from({length:n+1},(_,k)=>{const a=(a0+(a1-a0)*k/n)*Math.PI/180;return[cx+r*Math.cos(a),cy+r*Math.sin(a)];});
const star=(cx,cy,R,r)=>[[cx,cy+R],[cx+r,cy+r],[cx+R,cy],[cx+r,cy-r],[cx,cy-R],[cx-r,cy-r],[cx-R,cy],[cx-r,cy+r]];
const cloudPts=(ox,oy,s)=>[[24,40],[94,40],...arc(94,54,14,-90,60,6),...arc(72,70,18,20,150,8),...arc(46,68,18,40,170,8),...arc(28,54,14,100,270,6)].map(p=>[ox+(p[0]-60)*s+60,oy+(p[1]-60)*s+60]);
const boltPts=[[46,112],[100,112],[70,72],[104,72],[30,6],[52,58],[18,58]];
function box(g,c,w,h,dp,y0){for(const x of [-w/2,w/2])for(const y of [-h/2,h/2])seg([x,y+y0,-dp/2],[x,y+y0,dp/2],c,1,.75);for(const x of [-w/2,w/2])for(const z of [-dp/2,dp/2])seg([x,-h/2+y0,z],[x,h/2+y0,z],c,1,.75);for(const y of [-h/2,h/2])for(const z of [-dp/2,dp/2])seg([-w/2,y+y0,z],[w/2,y+y0,z],c,1,.75);}
const S={
'Unknown':(g)=>{L(g,arc(60,60,46,0,360,24),C.unk);L(g,[...arc(60,74,16,160,-60,10),[60,50],[60,44]],C.unk,{closed:false});L(g,arc(60,32,3,0,360,8),C.unk);},
'Bulb':(g)=>{L(g,[...arc(60,72,30,-50,230,16),[46,42],[74,42]],C.amber);L(g,[[46,34],[74,34]],C.amber,{closed:false});L(g,[[50,26],[70,26]],C.amber,{closed:false});},
'Speaker':(g)=>{L(g,[[18,48],[36,48],[58,30],[58,90],[36,72],[18,72]],C.green);L(g,arc(62,60,18,-45,45,6),C.green,{closed:false});L(g,arc(62,60,34,-45,45,8),C.green,{closed:false});},
'Cloud':(g)=>L(g,cloudPts(0,0,1),C.purple),
'Bolt':(g)=>{
 const shape=new T.Shape();
 boltPts.forEach(([x,y],i)=>i===0?shape.moveTo(x,y):shape.lineTo(x,y));
 shape.closePath();
 const fill=new T.ExtrudeGeometry(shape,{depth:12,bevelEnabled:false});
 fill.translate(-60,-60,-6);
 const positions=Array.from(fill.attributes.position.array,(v,i)=>v/6+(i%3===1?12:0));
 buckets[C.yel+':0.85']={color:C.yel,opacity:.85,positions};
 fill.dispose();
 L(g,boltPts,0xFFF3A0);
},
'Wall':(g)=>{L(g,[[14,24],[106,24],[106,96],[14,96]],C.grey);[[48],[72]].forEach(([y])=>L(g,[[14,y],[106,y]],C.grey,{closed:false}));[[60,72,96],[37,48,72],[83,48,72],[60,24,48]].forEach(([x,a,b])=>L(g,[[x,a],[x,b]],C.grey,{closed:false}));},
'Code':(g)=>{L(g,[[40,86],[16,60],[40,34]],C.blue,{closed:false});L(g,[[80,86],[104,60],[80,34]],C.blue,{closed:false});L(g,[[68,92],[52,28]],C.blue,{closed:false});},
'Chat':(g)=>L(g,[[14,40],[34,40],[28,20],[54,40],[106,40],[106,100],[14,100]],C.blue),
'Hourglass':(g)=>{L(g,[[36,100],[84,100],[62,60],[84,20],[36,20],[58,60]],C.blue);L(g,[[28,106],[92,106]],C.blue,{closed:false});L(g,[[28,14],[92,14]],C.blue,{closed:false});},
'Music':(g)=>{L(g,arc(38,30,11,0,360,12).map(p=>[p[0],30+(p[1]-30)*.7]),C.green);L(g,arc(82,40,11,0,360,12).map(p=>[p[0],40+(p[1]-40)*.7]),C.green);L(g,[[49,30],[49,98],[93,108],[93,40]],C.green,{closed:false});L(g,[[49,88],[93,98]],C.green,{closed:false});},
'Door':(g)=>{L(g,[[28,12],[28,106],[92,106],[92,12]],C.cyan,{closed:false});L(g,[[42,12],[42,92],[78,92],[78,12]],C.cyan,{closed:false});L(g,arc(70,52,3,0,360,8),C.cyan);},
'Star':(g)=>L(g,star(60,60,48,10),C.amber),
'Sparkle':(g)=>{L(g,star(50,56,40,8),C.amber);L(g,star(94,96,14,4),C.amber);},
'Flame':(g)=>{L(g,[[60,110],[66,92],[84,74],[94,50],[86,26],[60,12],[34,26],[26,50],[36,70],[46,62],[48,84]],C.orange);L(g,[[60,62],[70,44],[60,26],[50,44]],C.orange);},
'Picture':(g)=>{L(g,[[16,24],[104,24],[104,96],[16,96]],C.amber);L(g,[[20,28],[48,62],[62,46],[100,28]],C.amber,{closed:false});L(g,arc(40,76,7,0,360,10),C.amber);},
'Box':(g)=>box(g,C.blue,62,62,62,0),
'Trade':(g)=>{L(g,[[16,76],[104,76]],C.blue,{closed:false});L(g,[[90,90],[104,76],[90,62]],C.blue,{closed:false});L(g,[[104,44],[16,44]],C.blue,{closed:false});L(g,[[30,58],[16,44],[30,30]],C.blue,{closed:false});},
'Warp':(g)=>{L(g,arc(80,24,46,180,90,10),C.warp,{closed:false});L(g,[[80,88],[104,70],[80,52]],C.warp);},
'Radar':(g)=>{L(g,[[20,20],...arc(20,20,84,0,90,12)],C.teal);L(g,arc(20,20,56,0,90,8),C.teal,{closed:false});L(g,arc(20,20,30,0,90,6),C.teal,{closed:false});},
'Plate':(g)=>{box(g,C.blue,92,10,52,-38);L(g,[[60,110],[60,50]],C.blue,{closed:false,d:0});L(g,[[46,64],[60,50],[74,64]],C.blue,{closed:false,d:0});},
'Crosshair':(g)=>{L(g,arc(60,60,36,0,360,24),C.blue);[[[60,108],[60,80]],[[60,40],[60,12]],[[12,60],[40,60]],[[80,60],[108,60]]].forEach(p=>L(g,p,C.blue,{closed:false}));},
'Pin':(g)=>{L(g,[...arc(60,78,30,-30,210,16),[60,10]],C.teal);L(g,arc(60,78,10,0,360,12),C.teal);},
'Map':(g)=>{L(g,[[14,96],[42,108],[78,96],[106,108],[106,24],[78,12],[42,24],[14,12]],C.teal);L(g,[[42,24],[42,108]],C.teal,{closed:false});L(g,[[78,12],[78,96]],C.teal,{closed:false});},
'LightningCloud':(g)=>{L(g,cloudPts(0,22,0.8),C.amber);L(g,[[56,46],[70,46],[62,32],[72,32],[50,6],[56,22],[46,22]],C.amber,{d:8});},
'Camera':(g)=>{L(g,[[14,34],[78,34],[78,80],[14,80]],C.teal);L(g,[[78,50],[106,34],[106,80],[78,64]],C.teal);L(g,arc(30,94,11,0,360,12),C.teal);L(g,arc(60,94,11,0,360,12),C.teal);},
'Menu':(g)=>{[84,60,36].forEach(y=>{L(g,[[40,y],[104,y]],C.blue,{closed:false});L(g,arc(22,y,5,0,360,8),C.blue);});},
'Burst':(g)=>{for(let i=0;i<8;i++){const a=i*45*Math.PI/180;L(g,[[60+18*Math.cos(a),60+18*Math.sin(a)],[60+46*Math.cos(a),60+46*Math.sin(a)]],C.amber,{closed:false});}L(g,arc(60,60,8,0,360,10),C.amber);},
};

S[symbol]({add:function(){}});
const geometry=new T.BufferGeometry(), positions=[], materials=[];
Object.values(buckets).forEach(b=>{const start=positions.length/3;positions.push(...b.positions);geometry.addGroup(start,b.positions.length/3,materials.length);const m=new T.MeshBasicMaterial({color:b.color,transparent:true,opacity:b.opacity,depthWrite:false});m.userData.logicSymbolShared=true;materials.push(m);});
const pick=new T.BoxGeometry(20,20,20).toNonIndexed();pick.translate(0,12,0);const a=pick.attributes.position.array,start=positions.length/3;for(let i=0;i<a.length;i++)positions.push(a[i]);geometry.addGroup(start,a.length/3,materials.length);pick.dispose();const pm=new T.MeshBasicMaterial({transparent:true,opacity:0,depthWrite:false});pm.userData.logicSymbolShared=true;materials.push(pm);
geometry.setAttribute('position',new T.Float32BufferAttribute(positions,3));geometry.computeBoundingBox();geometry.computeBoundingSphere();geometry.userData.logicSymbolShared=true;
return {geometry:geometry,materials:materials};
}
