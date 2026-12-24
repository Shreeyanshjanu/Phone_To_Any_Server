const fs=require('fs');
const req=(name,method,path,{body,tests=[],base='notes',auth=false,pre}={})=>({name,event:[{listen:'test',script:{exec:tests}},...(pre?[{listen:'prerequest',script:{exec:pre}}]:[])],request:{method,header:[{key:'Content-Type',value:'application/json'},...(auth?[{key:'Authorization',value:'Bearer {{token}}'}]:[])],url:{raw:`{{${base}Url}}${path}`,host:[`{{${base}Url}}`],path:path.split('/').filter(Boolean)},...(body!==undefined?{body:{mode:'raw',raw:typeof body==='string'?body:JSON.stringify(body)}}:{})}});
const st=c=>`pm.test('status ${c}',()=>pm.response.to.have.status(${c}));`;
const notes=[
 req('Welcome','GET','/',{tests:[st(200),"pm.test('has docs',()=>pm.expect(pm.response.json().docs).to.eql('/docs'));"]}),
 req('Health (engine guard)','GET','/_phone/health',{tests:[st(200),"pm.test('ok',()=>pm.expect(pm.response.text()).to.eql('ok'));"]}),
 req('Create note','POST','/notes',{body:{text:'  Buy milk  ',pinned:false},tests:[st(201),"const j=pm.response.json();pm.collectionVariables.set('noteId',j.id);pm.test('trimmed',()=>pm.expect(j.text).to.eql('Buy milk'));pm.test('ids',()=>pm.expect(j.id).to.be.a('number'));"]}),
 req('Create pinned note','POST','/notes',{body:{text:'Pinned idea',pinned:true},tests:[st(201)]}),
 req('Create note - blank text (422)','POST','/notes',{body:{text:'   '},tests:[st(422)]}),
 req('Create note - missing body (422)','POST','/notes',{body:'{}',tests:[st(422)]}),
 req('Create note - malformed JSON (422)','POST','/notes',{body:'{bad',tests:[st(422)]}),
 req('Create note - too long (422)','POST','/notes',{body:{text:'x'.repeat(2001)},tests:[st(422)]}),
 req('List notes (pinned first)','GET','/notes',{tests:[st(200),"const j=pm.response.json();pm.test('array',()=>pm.expect(j).to.be.an('array').with.length.greaterThan(1));pm.test('pinned first',()=>pm.expect(j[0].pinned).to.be.true);"]}),
 req('Search notes','GET','/notes?q=milk',{tests:[st(200),"pm.test('match',()=>pm.response.json().forEach(n=>pm.expect(n.text.toLowerCase()).to.include('milk')));"]}),
 req('Search wildcard escaped','GET','/notes?q=%25',{tests:[st(200),"pm.test('no false match',()=>pm.expect(pm.response.json()).to.have.length(0));"]}),
 req('List - invalid limit (422)','GET','/notes?limit=0',{tests:[st(422)]}),
 req('Get note','GET','/notes/{{noteId}}',{tests:[st(200),"pm.test('same id',()=>pm.expect(pm.response.json().id).to.eql(+pm.collectionVariables.get('noteId')));"]}),
 req('Get note - not found (404)','GET','/notes/999999',{tests:[st(404)]}),
 req('Get note - bad id (422)','GET','/notes/abc',{tests:[st(422)]}),
 req('Update note','PATCH','/notes/{{noteId}}',{body:{text:'Buy oat milk',pinned:true},tests:[st(200),"const j=pm.response.json();pm.test('updated',()=>{pm.expect(j.text).to.eql('Buy oat milk');pm.expect(j.pinned).to.be.true;});"]}),
 req('Update note - empty patch (400)','PATCH','/notes/{{noteId}}',{body:{},tests:[st(400)]}),
 req('Update note - not found (404)','PATCH','/notes/999999',{body:{pinned:true},tests:[st(404)]}),
 req('Delete note','DELETE','/notes/{{noteId}}',{tests:[st(204)]}),
 req('Verify deleted (404)','GET','/notes/{{noteId}}',{tests:[st(404)]}),
 req('Delete again (404)','DELETE','/notes/{{noteId}}',{tests:[st(404)]}),
];
const P='portal';const u="pm.collectionVariables.get('user')";
const portal=[
 req('Home page (HTML)','GET','/',{base:P,tests:[st(200),"pm.test('html',()=>pm.expect(pm.response.headers.get('Content-Type')).to.include('text/html'));"]}),
 req('Info','GET','/api/info',{base:P,tests:[st(200)]}),
 req('Me - no auth (401)','GET','/api/auth/me',{base:P,tests:[st(401)],pre:["pm.cookies.clear&&pm.cookies.clear();pm.collectionVariables.set('user','qa_'+Date.now());"]}),
 req('Register - short password (400)','POST','/api/auth/register',{base:P,body:'{"username":"{{user}}","password":"short"}',tests:[st(400)]}),
 req('Register - short username (400)','POST','/api/auth/register',{base:P,body:{username:'ab',password:'longenough1'},tests:[st(400)]}),
 req('Register','POST','/api/auth/register',{base:P,body:'{"username":"{{user}}","password":"S3cure-pass"}',tests:[st(200),"pm.test('token',()=>pm.expect(pm.response.json().token).to.be.a('string'));"]}),
 req('Register - duplicate (409)','POST','/api/auth/register',{base:P,body:'{"username":"{{user}}","password":"S3cure-pass"}',tests:[st(409)]}),
 req('Login - wrong password (401)','POST','/api/auth/login',{base:P,body:'{"username":"{{user}}","password":"wrong-pass"}',tests:[st(401)]}),
 req('Login','POST','/api/auth/login',{base:P,body:'{"username":"{{user}}","password":"S3cure-pass"}',tests:[st(200),"pm.collectionVariables.set('token',pm.response.json().token);"]}),
 req('Me','GET','/api/auth/me',{base:P,auth:true,tests:[st(200),`pm.test('user',()=>pm.expect(pm.response.json().user.username).to.eql(${u}));`]}),
 req('Me - bad token (401)','GET','/api/auth/me',{base:P,tests:[st(401)],pre:["pm.request.headers.upsert({key:'Authorization',value:'Bearer nope'});"]}),
 req('Create table','POST','/api/tables',{base:P,auth:true,body:{name:'contacts',columns:['name','email','name']},tests:[st(200),"pm.test('dedup',()=>pm.expect(pm.response.json().columns).to.eql(['name','email']));"]}),
 req('Create table - SQL injection name (400)','POST','/api/tables',{base:P,auth:true,body:{name:'x; DROP TABLE users',columns:['a']},tests:[st(400)]}),
 req('Create table - reserved (400)','POST','/api/tables',{base:P,auth:true,body:{name:'users',columns:['a']},tests:[st(400)]}),
 req('Create table - no columns (400)','POST','/api/tables',{base:P,auth:true,body:{name:'empty_t',columns:[' ']},tests:[st(400)]}),
 req('List tables','GET','/api/tables',{base:P,auth:true,tests:[st(200),"pm.test('contacts',()=>pm.expect(pm.response.json().tables).to.have.property('contacts'));pm.test('internal hidden',()=>pm.expect(pm.response.json().tables).to.not.have.property('users'));"]}),
 req('Insert row','POST','/api/tables/contacts',{base:P,auth:true,body:{name:'Ada',email:'ada@example.com'},tests:[st(200),"pm.collectionVariables.set('rowid',pm.response.json().rowid);"]}),
 req('Insert row - unknown column (400)','POST','/api/tables/contacts',{base:P,auth:true,body:{phone:'1'},tests:[st(400)]}),
 req('Read rows','GET','/api/tables/contacts?limit=10',{base:P,auth:true,tests:[st(200),"pm.test('row present',()=>pm.expect(pm.response.json().rows.some(r=>r.email==='ada@example.com')).to.be.true);"]}),
 req('Read rows - missing table (404)','GET','/api/tables/nope_table',{base:P,auth:true,tests:[st(404)]}),
 req('Tables - invalid token overrides cookie (401)','GET','/api/tables',{base:P,tests:[st(401)],pre:["pm.request.headers.upsert({key:'Authorization',value:'Bearer invalid'});"]}),
 req('Delete row','DELETE','/api/tables/contacts/{{rowid}}',{base:P,auth:true,tests:[st(200)]}),
 req('Delete row - again (404)','DELETE','/api/tables/contacts/{{rowid}}',{base:P,auth:true,tests:[st(404)]}),
 req('Logout','POST','/api/auth/logout',{base:P,auth:true,tests:[st(200)]}),
 req('Me - after logout (401)','GET','/api/auth/me',{base:P,auth:true,tests:[st(401)]}),
];
fs.writeFileSync('postman/PhoneToAnyServer.postman_collection.json',JSON.stringify({info:{name:'Phone to Any Server - Templates',schema:'https://schema.getpostman.com/json/collection/v2.1.0/collection.json'},item:[{name:'Pocket Notes API',item:notes},{name:'Auth & Data Portal',item:portal}],variable:[{key:'notesUrl',value:'http://127.0.0.1:8001'},{key:'portalUrl',value:'http://127.0.0.1:8002'},{key:'token',value:''},{key:'noteId',value:''},{key:'rowid',value:''},{key:'user',value:''}]},null,2));
console.log(notes.length+portal.length,'requests');

