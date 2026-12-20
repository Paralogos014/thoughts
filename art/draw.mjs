// Hand-authored pixel sprites for Thoughts. Regenerate with node art/draw.mjs.
// Only Node's standard library is used. No game files or downloaded sprites are inputs.
import {deflateSync} from 'node:zlib'
import {mkdirSync, writeFileSync} from 'node:fs'
const base = new URL('../src/main/resources/assets/thoughts/textures/gui/', import.meta.url)
mkdirSync(base,{recursive:true})
const be=n=>{const b=Buffer.alloc(4);b.writeUInt32BE(n>>>0);return b}
function chunk(name,data) {
  const raw=Buffer.concat([Buffer.from(name),data]);let c=-1
  for(const x of raw){c^=x;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0)}
  return Buffer.concat([be(data.length),raw,be(c^-1)])
}
let w,h,bits,seed=19897
const rand=n=>((seed=Math.imul(1664525,seed)+1013904223>>>0)>>>6)%n
function start(a,b){w=a;h=b;bits=Buffer.alloc((w*4+1)*h)}
function png(name){
  writeFileSync(new URL(name+'.png',base),Buffer.concat([
    Buffer.from([137,80,78,71,13,10,26,10]),
    chunk('IHDR',Buffer.concat([be(w),be(h),Buffer.from([8,6,0,0,0])])),
    chunk('IDAT',deflateSync(bits,{level:9})),chunk('IEND',Buffer.alloc(0))]))
}
function p(x,y,c){
  if(x<0||x>=w||y<0||y>=h)return
  bits.writeUInt32BE(parseInt(c.length==6?c+'ff':c,16),(w*4+1)*y+1+x*4)
}
function box(x,y,a,b,c){for(let j=0;j<b;j++)for(let i=0;i<a;i++)p(x+i,y+j,c)}
function line(x,y,a,b,c){
  const n=Math.max(1,Math.abs(x-a),Math.abs(y-b))
  for(let i=0;i<=n;i++)p(Math.round(x+(a-x)*i/n),Math.round(y+(b-y)*i/n),c)
}
function spark(x,y,c,l=2){box(x-l,y,2*l+1,1,c);box(x,y-l,1,l*2+1,c)}
function sprite(data,x,y,palette,s=1){
  let j=0
  for(const row of data.trim().split('\n')){
    let i=0
    for(const k of row.trim()){if(palette[k])box(x+i*s,y+j*s,s,s,palette[k]);i++}
    j++
  }
}
// Each motif is legible in silhouette. The same silhouette is debossed in the page corners.
const themes=[
 // Dark ink, cloth, trim, pale, paper, paper fleck, small engraving
 ['note','29432D','487344','87AD54','C8D97C','F3E6C0','ECDAAF','BDAD79',
`..........####..
.........#wwwB#.
.......##wwwwB#.
......#wwwawB#..
.....#wwwaBBb#..
....#wwwawBb#...
....#wwawBb#....
...#wwawB#......
...#wawBB#......
...#awBb#.......
..#GGB##........
.#Gg##..........
.#g#............
.#.....######...
..#####......##.
................`,
`......xx.
.....xx..
...xx..x.
..xx..x..
..x..x...
..xxx....
.x.......
x........`],
 ['timer','61351D','A54925','DE832F','FFCA59','F8E5BD','EFDAAD','CA9966',
`..###########...
..#YYYYYYYYG#...
..#Ggggggggg#...
...#wW...Ww#....
...#wY...Yw#....
....#wYYYw#.....
.....#wYw#......
......#Y#.......
......#Y#.......
.....#w.w#......
....#w.Y.w#.....
...#w.YYY.w#....
...#wYYYYYw#....
..#YYYYYYYYG#...
..#Ggggggggg#...
..###########...`,
`xxxxxxxxx
.x.....x.
..x...x..
...x.x...
....x....
...x.x...
..x...x..
.x.....x.
xxxxxxxxx`],
 ['memory','463061','77538D','AA7EBC','EDB1E1','F3E1D4','EAD4CB','BD92A8',
`.......##.......
......#ww#...Y..
.....#wWwa#.YYY.
..#..#wWwa#..Y..
.#w#.#WawB#.....
.#wW##WaBB#..##.
.#aWW#waBb#.#ww#
..#aWa#aBb##wAa#
..#baW#ABb#wAab#
...#baA#BBWAab#.
.##.#bA#bWAab#..
#wW##bA#bWbb##..
.#aAAbb#bbbAwW#.
..##bbbbbaAbb#..
....#########...
................`,
`....x....
...x.x...
..x...x..
.x..x..x.
x..xxx..x
.x..x..x.
..x...x..
...x.x...
....x....`],
 ['listen','154847','217977','3AA8A6','9BDFCD','E6E6C8','D7DEB8','83ACA0',
`......########..
....##wwwwwWWA#.
...#wwAAAAaaAB#.
..#wAaaBBBBbaB#.
.#wAaBbb#bBbaB#.
.#wAab##A#BaBb#.
#wAAa#Awa#BaBb#.
#wAab#Aa##aBb#..
#wAabB###aBb#...
#WAaBbaaaBb#....
.#AAaBBbbb#..#..
.#WAAaaBB#..#...
..#WwaBb#..#..#.
...#GGg#.....#..
...#Yg#....##...
....##..........`,
`..xxxxx..
.x.....x.
x..xxx..x
x.x...x.x
x.x.x.x.x
x..xxx..x
.x.....x.
..xxxxx..
....x....`],
 ['decision','28365A','3F5A93','638FC1','98CDF2','EEE3CA','E3D8BD','8D9EB8',
`......####......
.....#YwYG#.....
.....#YGGg#.....
......####......
.......gg.......
..############..
..#g###..###g#..
.####......####.
#wAAB#....#wAAB#
#AaBb#....#AaBb#
.####......####.
..gg........gg..
..gg...##...gg..
..#####Yw#####..
......#Gg#......
.......##.......`,
`...xxx...
...x.x...
...xxx...
....x....
.xxxxxxx.
.x.....x.
xxx...xxx
x.x...x.x
xxx...xxx`],
 ['calc','5D2C2F','91413E','C56449','F8BB69','F5E4C8','EAD6BA','BC9282',
`................
.##############.
.#GGGGGGGGGGGg#.
.#g##########g#.
.#g#wY#####A#g#.
.#g#GGgggggB#g#.
.#g##########g#.
.#g#A####wY##g#.
.#g#BggggGGg#g#.
.#g##########g#.
.#g#wY##wY###g#.
.#g#GGggGGgg#g#.
.#g##########g#.
.#GGGGGGGGGGGg#.
.##############.
................`,
`..x...x..
..x...x..
xxxxxxxxx
..x...x..
..x...x..
..x...x..
xxxxxxxxx
..x...x..
..x...x..`]
]
function palette(t) {
  return {'#':'30212B',Y:'FFE692',G:'DE9A40',g:'99512B',w:'FFFEEC',W:'E1ECFD',b:t[1],B:t[2],a:t[3],A:t[4]}
}
function blend(f,b,k) {
  return [0,2,4].map(i=>Math.round(parseInt(f.slice(i,i+2),16)*k+parseInt(b.slice(i,i+2),16)*(1-k)).toString(16).padStart(2,'0')).join('')
}
start(96,16)
for(const [i,t] of themes.entries())sprite(t[8],i*16,0,palette(t))
png('seals')
start(128,128)
for(let y=0;y<128;y+=16){
  for(let x=0;x<128;x++){
    let tone=rand(3)
    for(let i=0;i<16;i++){
      if(rand(14)==0)tone=rand(3)
      let base=['38272A','39282B','3D2A2B'][tone]
      p(x,y+i,i==0?'281C22':i==1?'443030':i==15?'302126':base)
    }
  }
  for(let i=0;i<22;i++)box(rand(128),y+3+rand(12),rand(9)+2,1,rand(2)?'412D2D':'342327')
  box((y*5+15)%128,y,1,16,'2A1D24')
}
png('desk')

for(const t of themes){
  const [name,dark,cloth,edge,fair,paper,smudge,print,icon,mark]=t
  start(128,128)
  box(0,0,128,128,paper)
  for(let i=0;i<1200;i++)box(rand(128),rand(128),rand(4)+1,1,rand(3)?blend(smudge,paper,.53):blend('FFFCEE',paper,.31))
  for(let i=0;i<95;i++)p(rand(128),rand(128),smudge)
  const faint=blend(print,paper,.23)
  for(let y=0;y<128;y+=32)for(let x=0;x<128;x+=32){
    let a=x+4+(y%64==0?16:0), b=y+7
    if(name=='memory') {spark(a,b,faint,1);spark(a+4,b+5,faint,2)}
    if(name=='listen')for(let j=0;j<3;j++)box(a+j*2,b-j+3,1,2*j+1,faint)
    if(name=='timer'){p(a,b,faint);p(a+2,b,faint);p(a+1,b-1,faint);p(a+1,b+1,faint)}
    if(name=='decision'||name=='calc') {spark(x+4,y+4,faint,1);p(x+20,y+4,faint);p(x+4,y+20,faint);p(x+20,y+20,faint)}
    if(name=='note') {line(a,b+3,a+3,b,faint);line(a,b+2,a+2,b,faint)}
  }
  png(name+'_paper')
  start(128,32)
  box(0,0,128,32,cloth)
  for(let i=0;i<760;i++)box(rand(128),rand(32),rand(3)+1,1,rand(2)?blend(edge,cloth,.17):blend(dark,cloth,.22))
  for(let i=0;i<128;i+=32){
    sprite(mark,i+1,11,{x:blend(dark,cloth,.6)})
    spark(i+21,15,blend(edge,cloth,.6),2)
    p(i+21,15,blend(fair,cloth,.6))
    box(i+13,15,3,1,blend(edge,cloth,.6))
    box(i+27,15,3,1,blend(edge,cloth,.6))
    for(let j=0;j<32;j+=4){box(i+j,2,2,1,blend(fair,cloth,.55));box(i+j,29,2,1,blend(fair,cloth,.55))}
  }
  png(name+'_cloth')
  // Corner engravings. Taper the strokes to read like ink sinking into handmade paper.
  start(112,68)
  const shade=print+'a3', thin=print+'70', deep=blend(dark,print,.35)+'ba'
  if(name=='note'){
    for(let i=0;i<3;i++){
      let x=111-i*9,y=67
      for(let j=0;j<6;j++){
        let a=x-3-i,b=y-7+i
        line(x,y,a,b,deep)
        x=a;y=b
        for(let n=1;n<7;n++)box(x-n,y-1-Math.floor(n/3),1,n<5?3:2,shade)
        if(j%2==0)for(let n=1;n<6;n++)box(x+n-1,y-n-2,n<3?2:1,3,shade)
      }
      line(x,y,x-4,y-5,thin)
    }
    sprite(mark,37,48,{x:shade})
  } else if(name=='timer'){
    for(let i=0;i<=90;i++){
      let a=i*Math.PI/180,c=Math.cos(a),s=Math.sin(a)
      for(const radius of [37,39,56,59])p(107-Math.round(c*radius),64-Math.round(s*radius),shade)
      if(i%5==0)line(107-Math.round(c*55),64-Math.round(s*55),107-Math.round(c*(i%15?52:45)),64-Math.round(s*(i%15?52:45)),deep)
    }
    line(107,64,89,37,deep);line(107,64,83,54,deep);spark(106,63,deep,4)
  } else if(name=='memory'){
    for(let i=0;i<4;i++){
      const x=48+17*i,y=[47,30,42,14][i]
      line(x-7,68,x-7,y+7,shade);line(x-7,y+7,x,y,deep);line(x,y,x+7,y+7,deep)
      line(x+7,y+7,x+7,68,shade);line(x,y+12,x,68,thin)
      line(x-7,y+7,x,y+12,thin);line(x,y+12,x+7,y+7,thin)
    }
    spark(59,16,deep,3);spark(53,22,shade,1)
  } else if(name=='listen'){
    for(let j=0;j<4;j++)for(let x=0;x<112;x++){
      let y=65-((x+8)*.09)*(j+1)+Math.sin(x/9+j*.7)*x/17
      p(x,Math.floor(y),j%2?shade:thin)
    }
    for(const [x,y] of [[80,17],[43,35],[97,8]]){
      box(x,y,4,3,deep);box(x+3,y-7,1,8,deep);box(x+4,y-7,3,2,deep)
    }
  } else if(name=='decision'){
    for(const [x,y,a,b] of [[109,63,86,36],[86,36,61,14],[86,36,48,49],[48,49,24,34],[109,63,107,11]]){
      line(x,y,x,b,shade);line(x,b,a,b,shade)
      box(a-3,b-3,7,7,deep);box(a-2,b-2,5,5,paper+'88');box(a-1,b-1,3,3,deep)
    }
  } else {
    for(let i=0;i<5;i++){let x=52+12*i
      line(x,66,x,32,deep)
      for(let j=0;j<[2,4,1,3,5][i];j++){box(x-4,60-j*6,9,5,shade);box(x-3,61-j*6,7,1,deep)}
    }
  }
  png(name+'_etch')
  // Open notebook with a floating thought, a recognisable empty state and a form illustration.
  start(96,64)
  const outline='422A25',gold='EFB953',shadeGold='B3763B'
  box(8,55,80,4,print+'58');box(13,59,70,1,print+'58')
  for(let i=0;i<2;i++)for(let x=0;x<36;x++){
    let a=i?48+x:47-x,b=36-Math.floor(Math.min(x,32)/8)
    if(x>25)b+=Math.floor((x-25)/4)
    const n=Math.floor(x/7)
    box(a,b+5,1,16,outline)
    box(a,b+4,1,14,cloth)
    box(a,b-1,1,16,outline);box(a,b,1,14,'C38E57');box(a,b+1,1,12,'F6D399')
    box(a,b,1,10,(x<3||x>33)?'D9AC72':'FFF4C9')
    if(x>4&&x<30)for(let r=2;r<9;r+=3)if(x<30-(r==8?6:0))p(a,b+r,'C69963')
    if(x<3||x>32){box(a,b+15,1,3,gold);p(a,b+17,shadeGold)}
  }
  box(45,54,6,6,outline);box(46,54,4,5,edge)
  box(25,45,6,13,cloth);box(26,45,1,12,edge);box(29,45,1,12,edge)
  box(25,58,2,2,cloth);box(29,58,2,2,cloth)
  for(const [x,y] of [[20,9],[69,13],[80,25],[30,27]]){spark(x,y,edge,2);p(x,y,'fff2b9');}
  for(const [x,y] of [[34,5],[11,18],[63,6],[76,10],[64,31],[25,19]])box(x,y,2,2,print)
  sprite(icon,32,1,palette(t),2)
  png(name+'_front')
}
