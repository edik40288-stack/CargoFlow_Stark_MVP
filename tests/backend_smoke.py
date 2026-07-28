from fastapi.testclient import TestClient
import os, sys, uuid
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'backend'))
import app

client = TestClient(app.app)
suffix = uuid.uuid4().hex[:8]
ca = client.post('/client/auth/demo', json={'phone': f'+7000{suffix}', 'name': 'Smoke Client', 'company': 'Test'}); assert ca.status_code == 200, ca.text
ct = ca.json()['token']; ch={'Authorization':f'Bearer {ct}'}
da = client.post('/driver/auth/demo', json={'phone': f'+7999{suffix}', 'name':'Smoke Driver','vehicle':'Volvo FH','plate':'TEST','vehicle_type':'truck','capacity_kg':20000,'volume_m3':82}); assert da.status_code == 200, da.text
dt = da.json()['token']; dh={'Authorization':f'Bearer {dt}'}
q = client.post('/client/quotes', headers=ch, json={'from_address':'Prague','to_address':'Berlin','weight_kg':1000,'volume_m3':8,'vehicle_type':'truck'}); assert q.status_code == 200, q.text
order = client.post('/client/orders', headers=ch, json={'from_address':'Prague','to_address':'Berlin','cargo_type':'Pallets','weight_kg':1000,'volume_m3':8,'vehicle_type':'truck'}); assert order.status_code == 201, order.text
oid=order.json()['id']
av = client.get('/driver/orders/available', headers=dh); assert av.status_code == 200 and any(x['id']==oid for x in av.json()['items']), av.text
offer = client.post(f'/driver/orders/{oid}/offers', headers=dh, json={'price':50000,'eta_days':2,'comment':'Ready'}); assert offer.status_code == 201, offer.text
accept = client.post(f'/client/orders/{oid}/accept-offer', headers=ch, json={'offer_id':offer.json()['id']}); assert accept.status_code == 200, accept.text
pay = client.post(f'/client/orders/{oid}/payments', headers=ch, json={'card_number':'4242424242424242','amount':50000,'method':'card'}); assert pay.status_code == 201, pay.text
for status in ['DRIVER_TO_PICKUP','DRIVER_AT_PICKUP','CARGO_LOADED','IN_TRANSIT','AT_DESTINATION','DELIVERED']:
    r=client.post(f'/driver/orders/{oid}/status', headers=dh, json={'status':status,'note':'smoke'}); assert r.status_code == 200, (status,r.text)
complete=client.post(f'/client/orders/{oid}/complete',headers=ch); assert complete.status_code == 200, complete.text
print('BACKEND_SMOKE_OK')
