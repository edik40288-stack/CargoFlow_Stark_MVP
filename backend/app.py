from fastapi import FastAPI, HTTPException, Header
from pydantic import BaseModel, Field
from typing import Optional
from pathlib import Path
from dotenv import load_dotenv
import sqlite3, secrets, time, os, math, hashlib

ROOT = Path(__file__).resolve().parent.parent
load_dotenv(ROOT / ".env")
BASE = Path(__file__).resolve().parent
DB = BASE / "data" / "cargoflow.db"
DB.parent.mkdir(parents=True, exist_ok=True)

app = FastAPI(title="CargoFlow Complete Local API", version="1.0.0")

def now(): return int(time.time())
def conn():
    c = sqlite3.connect(DB, timeout=30)
    c.row_factory = sqlite3.Row
    c.execute("PRAGMA foreign_keys=ON")
    c.execute("PRAGMA journal_mode=WAL")
    return c
def rows(items): return [dict(x) for x in items]

def init():
    c=conn()
    c.executescript("""
    CREATE TABLE IF NOT EXISTS users(
      id INTEGER PRIMARY KEY AUTOINCREMENT, phone TEXT UNIQUE NOT NULL, name TEXT NOT NULL,
      company TEXT DEFAULT '', email TEXT DEFAULT '', language TEXT DEFAULT 'ru',
      token TEXT UNIQUE, verified INTEGER DEFAULT 1, created_at INTEGER NOT NULL);
    CREATE TABLE IF NOT EXISTS client_addresses(
      id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, label TEXT, address TEXT,
      contact_name TEXT, contact_phone TEXT, lat REAL, lon REAL, created_at INTEGER);
    CREATE TABLE IF NOT EXISTS drivers(
      id INTEGER PRIMARY KEY AUTOINCREMENT, phone TEXT UNIQUE NOT NULL, name TEXT NOT NULL,
      email TEXT DEFAULT '', vehicle TEXT, plate TEXT, vehicle_type TEXT DEFAULT 'truck',
      capacity_kg REAL DEFAULT 20000, volume_m3 REAL DEFAULT 82, token TEXT UNIQUE,
      online INTEGER DEFAULT 1, verified INTEGER DEFAULT 1, rating REAL DEFAULT 4.9,
      completed_trips INTEGER DEFAULT 0, balance REAL DEFAULT 0, created_at INTEGER NOT NULL);
    CREATE TABLE IF NOT EXISTS driver_documents(
      id INTEGER PRIMARY KEY AUTOINCREMENT, driver_id INTEGER, doc_type TEXT, number TEXT,
      status TEXT DEFAULT 'VERIFIED', expires_at TEXT, created_at INTEGER);
    CREATE TABLE IF NOT EXISTS orders(
      id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL,
      from_address TEXT NOT NULL, to_address TEXT NOT NULL, from_contact TEXT DEFAULT '',
      to_contact TEXT DEFAULT '', cargo_type TEXT NOT NULL, description TEXT DEFAULT '',
      weight_kg REAL NOT NULL, volume_m3 REAL NOT NULL, pieces INTEGER DEFAULT 1,
      pickup_at TEXT DEFAULT '', delivery_by TEXT DEFAULT '', note TEXT DEFAULT '',
      service_type TEXT DEFAULT 'door_to_door', vehicle_type TEXT DEFAULT 'truck',
      storage INTEGER DEFAULT 0, insurance INTEGER DEFAULT 0, urgent INTEGER DEFAULT 0,
      fragile INTEGER DEFAULT 0, loaders INTEGER DEFAULT 0, declared_value REAL DEFAULT 0,
      price REAL NOT NULL, status TEXT NOT NULL, paid INTEGER DEFAULT 0,
      accepted_offer_id INTEGER, assigned_driver_id INTEGER, recipient_code TEXT,
      created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL);
    CREATE TABLE IF NOT EXISTS offers(
      id INTEGER PRIMARY KEY AUTOINCREMENT, order_id INTEGER NOT NULL, driver_id INTEGER NOT NULL,
      driver_name TEXT, price REAL, rating REAL, eta_days INTEGER, vehicle TEXT,
      comment TEXT DEFAULT '', status TEXT DEFAULT 'PENDING', created_at INTEGER);
    CREATE TABLE IF NOT EXISTS payments(
      id INTEGER PRIMARY KEY AUTOINCREMENT, order_id INTEGER, user_id INTEGER, amount REAL,
      status TEXT, provider TEXT, provider_ref TEXT, method TEXT, created_at INTEGER);
    CREATE TABLE IF NOT EXISTS refunds(
      id INTEGER PRIMARY KEY AUTOINCREMENT, payment_id INTEGER, amount REAL, status TEXT,
      provider_ref TEXT, created_at INTEGER);
    CREATE TABLE IF NOT EXISTS messages(
      id INTEGER PRIMARY KEY AUTOINCREMENT, order_id INTEGER, sender_type TEXT, sender_id INTEGER,
      text TEXT, attachment_url TEXT DEFAULT '', created_at INTEGER, read INTEGER DEFAULT 0);
    CREATE TABLE IF NOT EXISTS status_history(
      id INTEGER PRIMARY KEY AUTOINCREMENT, order_id INTEGER, status TEXT, note TEXT,
      actor_type TEXT, actor_id INTEGER, created_at INTEGER);
    CREATE TABLE IF NOT EXISTS notifications(
      id INTEGER PRIMARY KEY AUTOINCREMENT, owner_type TEXT, owner_id INTEGER, title TEXT,
      body TEXT, event_type TEXT, read INTEGER DEFAULT 0, created_at INTEGER);
    CREATE TABLE IF NOT EXISTS ratings(
      id INTEGER PRIMARY KEY AUTOINCREMENT, order_id INTEGER UNIQUE, user_id INTEGER,
      driver_id INTEGER, stars INTEGER, comment TEXT, created_at INTEGER);
    CREATE TABLE IF NOT EXISTS incidents(
      id INTEGER PRIMARY KEY AUTOINCREMENT, order_id INTEGER, reporter_type TEXT, reporter_id INTEGER,
      category TEXT, description TEXT, status TEXT DEFAULT 'OPEN', created_at INTEGER);
    CREATE TABLE IF NOT EXISTS support_tickets(
      id INTEGER PRIMARY KEY AUTOINCREMENT, owner_type TEXT, owner_id INTEGER, subject TEXT,
      message TEXT, status TEXT DEFAULT 'OPEN', created_at INTEGER);
    CREATE TABLE IF NOT EXISTS favorite_drivers(
      id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER, driver_id INTEGER,
      created_at INTEGER, UNIQUE(user_id,driver_id));
    CREATE TABLE IF NOT EXISTS promo_codes(
      code TEXT PRIMARY KEY, percent INTEGER, active INTEGER DEFAULT 1, expires_at INTEGER);
    CREATE TABLE IF NOT EXISTS provider_events(
      id INTEGER PRIMARY KEY AUTOINCREMENT, provider TEXT, event_type TEXT, payload TEXT,
      status TEXT, created_at INTEGER);
    """)
    c.execute("INSERT OR IGNORE INTO promo_codes(code,percent,active,expires_at) VALUES('START10',10,1,?)",(now()+31536000,))
    c.commit(); c.close()
init()

def bearer(h):
    if not h or not h.startswith("Bearer "): raise HTTPException(401,"Требуется авторизация")
    return h[7:]
def user(h):
    t=bearer(h); c=conn(); r=c.execute("SELECT * FROM users WHERE token=?",(t,)).fetchone(); c.close()
    if not r: raise HTTPException(401,"Недействительная сессия")
    return dict(r)
def driver(h):
    t=bearer(h); c=conn(); r=c.execute("SELECT * FROM drivers WHERE token=?",(t,)).fetchone(); c.close()
    if not r: raise HTTPException(401,"Недействительная сессия водителя")
    return dict(r)
def notify(c, typ, oid, title, body, event):
    c.execute("INSERT INTO notifications(owner_type,owner_id,title,body,event_type,created_at) VALUES(?,?,?,?,?,?)",
              (typ,oid,title,body,event,now()))
def history(c, oid, status, note, actor_type, actor_id):
    c.execute("INSERT INTO status_history(order_id,status,note,actor_type,actor_id,created_at) VALUES(?,?,?,?,?,?)",
              (oid,status,note,actor_type,actor_id,now()))
def route_distance(a,b):
    # deterministic sandbox estimate; production adapter is selected through MAPS_PROVIDER
    return max(25, min(6500, abs(hash(a+"→"+b)) % 2400 + 80))
def quote_total(x, promo_percent=0):
    km=route_distance(x.from_address,x.to_address)
    base=1800 + km*32 + max(x.weight_kg,1)*7.5 + max(x.volume_m3,0)*620
    if getattr(x,"vehicle_type","truck")=="van": base*=.72
    if getattr(x,"vehicle_type","truck")=="refrigerated": base*=1.30
    if getattr(x,"storage",False): base+=3500
    if getattr(x,"insurance",False): base+=max(1500,base*.015)
    if getattr(x,"urgent",False): base*=1.35
    if getattr(x,"fragile",False): base*=1.12
    if getattr(x,"loaders",False): base+=2800
    subtotal=round(base,2)
    discount=round(subtotal*promo_percent/100,2)
    return {"distance_km":km,"subtotal":subtotal,"discount":discount,
            "platform_fee":round((subtotal-discount)*.08,2),
            "total":round(subtotal-discount,2),"currency":"RUB"}

class ClientAuth(BaseModel):
    phone:str; name:str="Клиент"; company:str=""; email:str=""
class DriverAuth(BaseModel):
    phone:str; name:str="Водитель"; vehicle:str="Volvo FH"; plate:str=""
    vehicle_type:str="truck"; capacity_kg:float=20000; volume_m3:float=82
class QuoteIn(BaseModel):
    from_address:str; to_address:str; weight_kg:float=Field(ge=0); volume_m3:float=Field(ge=0)
    vehicle_type:str="truck"; storage:bool=False; insurance:bool=False; urgent:bool=False
    fragile:bool=False; loaders:bool=False; promo_code:str=""
class OrderIn(QuoteIn):
    from_contact:str=""; to_contact:str=""; cargo_type:str; description:str=""
    pieces:int=1; pickup_at:str=""; delivery_by:str=""; note:str=""
    service_type:str="door_to_door"; declared_value:float=0; quoted_price:float=0
class AddressIn(BaseModel):
    label:str; address:str; contact_name:str=""; contact_phone:str=""
class OfferIn(BaseModel):
    price:float=Field(gt=0); eta_days:int=Field(ge=1,le=30); comment:str=""
class AcceptOffer(BaseModel): offer_id:int
class PaymentIn(BaseModel): card_number:str; amount:float; method:str="card"
class MessageIn(BaseModel): text:str
class StatusIn(BaseModel): status:str; note:str=""
class ToggleIn(BaseModel): online:bool
class RatingIn(BaseModel): stars:int=Field(ge=1,le=5); comment:str=""
class IncidentIn(BaseModel): category:str; description:str
class TicketIn(BaseModel): subject:str; message:str
class DocumentIn(BaseModel): doc_type:str; number:str; expires_at:str=""
class ProfileClient(BaseModel): name:str; company:str=""; email:str=""; language:str="ru"
class ProfileDriver(BaseModel):
    name:str; email:str=""; vehicle:str; plate:str; vehicle_type:str="truck"
    capacity_kg:float=20000; volume_m3:float=82

@app.get("/health")
def health():
    return {"ok":True,"service":"CargoFlow Complete API","version":"1.0.0",
            "providers":{"sms":os.getenv("SMS_PROVIDER","sandbox"),
                         "payment":os.getenv("PAYMENT_PROVIDER","sandbox"),
                         "maps":os.getenv("MAPS_PROVIDER","sandbox"),
                         "push":os.getenv("PUSH_PROVIDER","sandbox"),
                         "storage":os.getenv("STORAGE_PROVIDER","local")}}

# CLIENT
@app.post("/client/auth/demo")
def client_auth(x:ClientAuth):
    if len(x.phone.strip())<5: raise HTTPException(400,"Введите номер телефона")
    c=conn(); r=c.execute("SELECT * FROM users WHERE phone=?",(x.phone.strip(),)).fetchone()
    tok=secrets.token_urlsafe(32)
    if r: c.execute("UPDATE users SET token=?,name=?,company=?,email=? WHERE id=?",(tok,x.name or r["name"],x.company,x.email,r["id"]))
    else: c.execute("INSERT INTO users(phone,name,company,email,token,created_at) VALUES(?,?,?,?,?,?)",(x.phone.strip(),x.name,x.company,x.email,tok,now()))
    c.commit(); r=c.execute("SELECT * FROM users WHERE token=?",(tok,)).fetchone(); c.close()
    return {"token":tok,"user":dict(r),"sms":{"provider":os.getenv("SMS_PROVIDER","sandbox"),"verified":True}}

@app.get("/client/me")
def client_me(authorization:Optional[str]=Header(None)): return user(authorization)

@app.put("/client/me")
def client_update(x:ProfileClient, authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    c.execute("UPDATE users SET name=?,company=?,email=?,language=? WHERE id=?",(x.name,x.company,x.email,x.language,u["id"]))
    c.commit(); r=c.execute("SELECT * FROM users WHERE id=?",(u["id"],)).fetchone(); c.close(); return dict(r)

@app.get("/client/dashboard")
def client_dashboard(authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    total=c.execute("SELECT COUNT(*) n FROM orders WHERE user_id=?",(u["id"],)).fetchone()["n"]
    active=c.execute("SELECT COUNT(*) n FROM orders WHERE user_id=? AND status NOT IN('COMPLETED','CANCELLED')",(u["id"],)).fetchone()["n"]
    unread=c.execute("SELECT COUNT(*) n FROM notifications WHERE owner_type='client' AND owner_id=? AND read=0",(u["id"],)).fetchone()["n"]
    spent=c.execute("SELECT COALESCE(SUM(amount),0) s FROM payments WHERE user_id=? AND status='SUCCEEDED'",(u["id"],)).fetchone()["s"]
    c.close(); return {"orders":total,"active":active,"unread":unread,"spent":spent}

@app.post("/client/quotes")
def client_quote(x:QuoteIn, authorization:Optional[str]=Header(None)):
    user(authorization); pct=0
    if x.promo_code:
        c=conn(); p=c.execute("SELECT * FROM promo_codes WHERE code=? AND active=1 AND expires_at>?",(x.promo_code.upper(),now())).fetchone(); c.close()
        if p: pct=p["percent"]
    result=quote_total(x,pct)
    result["eta_days"]=max(1,math.ceil(result["distance_km"]/600))
    result["provider"]=os.getenv("MAPS_PROVIDER","sandbox")
    return result

@app.post("/client/addresses",status_code=201)
def add_address(x:AddressIn, authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    cur=c.execute("INSERT INTO client_addresses(user_id,label,address,contact_name,contact_phone,created_at) VALUES(?,?,?,?,?,?)",
                  (u["id"],x.label,x.address,x.contact_name,x.contact_phone,now()))
    c.commit(); c.close(); return {"id":cur.lastrowid}

@app.get("/client/addresses")
def addresses(authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn(); r=c.execute("SELECT * FROM client_addresses WHERE user_id=? ORDER BY id DESC",(u["id"],)).fetchall(); c.close(); return {"items":rows(r)}

@app.post("/client/orders",status_code=201)
def create_order(x:OrderIn, authorization:Optional[str]=Header(None)):
    u=user(authorization)
    if not x.from_address.strip() or not x.to_address.strip() or not x.cargo_type.strip(): raise HTTPException(400,"Маршрут и груз обязательны")
    q=quote_total(x)
    price=x.quoted_price if x.quoted_price>0 else q["total"]
    code=str(secrets.randbelow(9000)+1000)
    c=conn()
    cur=c.execute("""INSERT INTO orders(user_id,from_address,to_address,from_contact,to_contact,cargo_type,description,
      weight_kg,volume_m3,pieces,pickup_at,delivery_by,note,service_type,vehicle_type,storage,insurance,urgent,
      fragile,loaders,declared_value,price,status,recipient_code,created_at,updated_at)
      VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
      (u["id"],x.from_address,x.to_address,x.from_contact,x.to_contact,x.cargo_type,x.description,
       x.weight_kg,x.volume_m3,x.pieces,x.pickup_at,x.delivery_by,x.note,x.service_type,x.vehicle_type,
       int(x.storage),int(x.insurance),int(x.urgent),int(x.fragile),int(x.loaders),x.declared_value,
       price,"RECEIVING_OFFERS",code,now(),now()))
    oid=cur.lastrowid
    history(c,oid,"RECEIVING_OFFERS","Заказ опубликован","client",u["id"])
    notify(c,"client",u["id"],"Заказ опубликован",f"Заказ #{oid} доступен водителям","ORDER_CREATED")
    c.commit(); c.close()
    return {"id":oid,"status":"RECEIVING_OFFERS","price":price,"recipient_code":code}

@app.get("/client/orders")
def client_orders(authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    r=c.execute("""SELECT o.*, d.name driver_name,d.vehicle driver_vehicle,d.rating driver_rating
                   FROM orders o LEFT JOIN drivers d ON d.id=o.assigned_driver_id
                   WHERE o.user_id=? ORDER BY o.id DESC""",(u["id"],)).fetchall(); c.close()
    return {"items":rows(r)}

@app.get("/client/orders/{oid}")
def client_order(oid:int,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    r=c.execute("""SELECT o.*,d.name driver_name,d.phone driver_phone,d.vehicle driver_vehicle,
                   d.plate driver_plate,d.rating driver_rating
                   FROM orders o LEFT JOIN drivers d ON d.id=o.assigned_driver_id
                   WHERE o.id=? AND o.user_id=?""",(oid,u["id"])).fetchone()
    if not r: c.close(); raise HTTPException(404,"Заказ не найден")
    d=dict(r)
    d["offers"]=rows(c.execute("SELECT * FROM offers WHERE order_id=? ORDER BY price",(oid,)).fetchall())
    d["history"]=rows(c.execute("SELECT * FROM status_history WHERE order_id=? ORDER BY id",(oid,)).fetchall())
    d["payments"]=rows(c.execute("SELECT * FROM payments WHERE order_id=? ORDER BY id DESC",(oid,)).fetchall())
    c.close(); return d

@app.post("/client/orders/{oid}/accept-offer")
def client_accept(oid:int,x:AcceptOffer,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    o=c.execute("SELECT * FROM orders WHERE id=? AND user_id=?",(oid,u["id"])).fetchone()
    f=c.execute("SELECT * FROM offers WHERE id=? AND order_id=? AND status='PENDING'",(x.offer_id,oid)).fetchone()
    if not o or not f: c.close(); raise HTTPException(404,"Предложение недоступно")
    c.execute("UPDATE offers SET status='ACCEPTED' WHERE id=?",(f["id"],))
    c.execute("UPDATE offers SET status='REJECTED' WHERE order_id=? AND id<>?",(oid,f["id"]))
    c.execute("UPDATE orders SET accepted_offer_id=?,assigned_driver_id=?,price=?,status='DRIVER_SELECTED',updated_at=? WHERE id=?",
              (f["id"],f["driver_id"],f["price"],now(),oid))
    history(c,oid,"DRIVER_SELECTED",f"Выбран водитель {f['driver_name']}","client",u["id"])
    notify(c,"driver",f["driver_id"],"Ваше предложение принято",f"Заказ #{oid} назначен вам","OFFER_ACCEPTED")
    c.commit(); c.close(); return {"ok":True,"status":"DRIVER_SELECTED"}

@app.post("/client/orders/{oid}/payments",status_code=201)
def client_pay(oid:int,x:PaymentIn,authorization:Optional[str]=Header(None)):
    u=user(authorization); digits="".join(ch for ch in x.card_number if ch.isdigit())
    if os.getenv("PAYMENT_PROVIDER","sandbox")=="sandbox" and digits!="4242424242424242":
        raise HTTPException(402,"Sandbox-карта: 4242 4242 4242 4242")
    c=conn(); o=c.execute("SELECT * FROM orders WHERE id=? AND user_id=?",(oid,u["id"])).fetchone()
    if not o: c.close(); raise HTTPException(404,"Заказ не найден")
    ref="PAY-"+secrets.token_hex(6).upper()
    c.execute("INSERT INTO payments(order_id,user_id,amount,status,provider,provider_ref,method,created_at) VALUES(?,?,?,?,?,?,?,?)",
              (oid,u["id"],x.amount,"SUCCEEDED",os.getenv("PAYMENT_PROVIDER","sandbox"),ref,x.method,now()))
    new_status="CONFIRMED" if o["assigned_driver_id"] else o["status"]
    c.execute("UPDATE orders SET paid=1,status=?,updated_at=? WHERE id=?",(new_status,now(),oid))
    history(c,oid,new_status,"Оплата авторизована","client",u["id"])
    notify(c,"client",u["id"],"Оплата подтверждена",f"Операция {ref}","PAYMENT_SUCCEEDED")
    if o["assigned_driver_id"]: notify(c,"driver",o["assigned_driver_id"],"Заказ оплачен",f"Заказ #{oid} готов к выполнению","ORDER_PAID")
    c.commit(); c.close(); return {"status":"SUCCEEDED","provider_ref":ref}

@app.post("/client/orders/{oid}/cancel")
def client_cancel(oid:int,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    o=c.execute("SELECT * FROM orders WHERE id=? AND user_id=?",(oid,u["id"])).fetchone()
    if not o: c.close(); raise HTTPException(404,"Заказ не найден")
    if o["status"] in ("CARGO_LOADED","IN_TRANSIT","AT_DESTINATION","DELIVERED","COMPLETED"):
        c.close(); raise HTTPException(409,"На этом этапе отмена только через поддержку")
    c.execute("UPDATE orders SET status='CANCELLED',updated_at=? WHERE id=?",(now(),oid))
    history(c,oid,"CANCELLED","Отменено клиентом","client",u["id"])
    c.commit(); c.close(); return {"ok":True}

@app.post("/client/orders/{oid}/complete")
def client_complete(oid:int,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    o=c.execute("SELECT * FROM orders WHERE id=? AND user_id=?",(oid,u["id"])).fetchone()
    if not o or o["status"]!="DELIVERED": c.close(); raise HTTPException(409,"Сначала водитель должен отметить доставку")
    c.execute("UPDATE orders SET status='COMPLETED',updated_at=? WHERE id=?",(now(),oid))
    if o["assigned_driver_id"]:
        payout=round(o["price"]*.88,2)
        c.execute("UPDATE drivers SET completed_trips=completed_trips+1,balance=balance+? WHERE id=?",(payout,o["assigned_driver_id"]))
    history(c,oid,"COMPLETED","Получение подтверждено клиентом","client",u["id"])
    c.commit(); c.close(); return {"ok":True}

@app.post("/client/orders/{oid}/rating",status_code=201)
def client_rating(oid:int,x:RatingIn,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn(); o=c.execute("SELECT * FROM orders WHERE id=? AND user_id=?",(oid,u["id"])).fetchone()
    if not o or not o["assigned_driver_id"]: c.close(); raise HTTPException(409,"Нет назначенного водителя")
    c.execute("INSERT OR REPLACE INTO ratings(order_id,user_id,driver_id,stars,comment,created_at) VALUES(?,?,?,?,?,?)",
              (oid,u["id"],o["assigned_driver_id"],x.stars,x.comment,now()))
    avg=c.execute("SELECT AVG(stars) a FROM ratings WHERE driver_id=?",(o["assigned_driver_id"],)).fetchone()["a"]
    c.execute("UPDATE drivers SET rating=? WHERE id=?",(round(avg,2),o["assigned_driver_id"]))
    c.commit(); c.close(); return {"ok":True,"rating":round(avg,2)}

@app.get("/client/orders/{oid}/messages")
def client_messages(oid:int,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    if not c.execute("SELECT 1 FROM orders WHERE id=? AND user_id=?",(oid,u["id"])).fetchone(): c.close(); raise HTTPException(404,"Заказ не найден")
    c.execute("UPDATE messages SET read=1 WHERE order_id=? AND sender_type='driver'",(oid,))
    r=c.execute("SELECT * FROM messages WHERE order_id=? ORDER BY id",(oid,)).fetchall(); c.commit(); c.close(); return {"items":rows(r)}

@app.post("/client/orders/{oid}/messages",status_code=201)
def client_send(oid:int,x:MessageIn,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn(); o=c.execute("SELECT * FROM orders WHERE id=? AND user_id=?",(oid,u["id"])).fetchone()
    if not o: c.close(); raise HTTPException(404,"Заказ не найден")
    c.execute("INSERT INTO messages(order_id,sender_type,sender_id,text,created_at) VALUES(?,?,?,?,?)",(oid,"client",u["id"],x.text.strip(),now()))
    if o["assigned_driver_id"]: notify(c,"driver",o["assigned_driver_id"],"Новое сообщение",f"Заказ #{oid}","MESSAGE")
    c.commit(); c.close(); return {"ok":True}

@app.get("/client/notifications")
def client_notifications(authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn(); r=c.execute("SELECT * FROM notifications WHERE owner_type='client' AND owner_id=? ORDER BY id DESC LIMIT 100",(u["id"],)).fetchall()
    c.execute("UPDATE notifications SET read=1 WHERE owner_type='client' AND owner_id=?",(u["id"],)); c.commit(); c.close(); return {"items":rows(r)}

@app.post("/client/favorites/{driver_id}",status_code=201)
def favorite(driver_id:int,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn(); c.execute("INSERT OR IGNORE INTO favorite_drivers(user_id,driver_id,created_at) VALUES(?,?,?)",(u["id"],driver_id,now())); c.commit(); c.close(); return {"ok":True}

@app.post("/client/orders/{oid}/incident",status_code=201)
def client_incident(oid:int,x:IncidentIn,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn()
    cur=c.execute("INSERT INTO incidents(order_id,reporter_type,reporter_id,category,description,created_at) VALUES(?,?,?,?,?,?)",
                  (oid,"client",u["id"],x.category,x.description,now()))
    c.commit(); c.close(); return {"id":cur.lastrowid,"status":"OPEN"}

@app.post("/client/support",status_code=201)
def client_support(x:TicketIn,authorization:Optional[str]=Header(None)):
    u=user(authorization); c=conn(); cur=c.execute("INSERT INTO support_tickets(owner_type,owner_id,subject,message,created_at) VALUES(?,?,?,?,?)",("client",u["id"],x.subject,x.message,now())); c.commit(); c.close(); return {"id":cur.lastrowid}

# DRIVER
@app.post("/driver/auth/demo")
def driver_auth(x:DriverAuth):
    if len(x.phone.strip())<5: raise HTTPException(400,"Введите номер телефона")
    c=conn(); r=c.execute("SELECT * FROM drivers WHERE phone=?",(x.phone.strip(),)).fetchone(); tok=secrets.token_urlsafe(32)
    if r:
        c.execute("""UPDATE drivers SET token=?,name=?,vehicle=?,plate=?,vehicle_type=?,capacity_kg=?,volume_m3=? WHERE id=?""",
                  (tok,x.name,x.vehicle,x.plate,x.vehicle_type,x.capacity_kg,x.volume_m3,r["id"]))
    else:
        c.execute("""INSERT INTO drivers(phone,name,vehicle,plate,vehicle_type,capacity_kg,volume_m3,token,created_at)
                     VALUES(?,?,?,?,?,?,?,?,?)""",(x.phone,x.name,x.vehicle,x.plate,x.vehicle_type,x.capacity_kg,x.volume_m3,tok,now()))
    c.commit(); r=c.execute("SELECT * FROM drivers WHERE token=?",(tok,)).fetchone(); c.close()
    return {"token":tok,"driver":dict(r),"kyc":{"provider":os.getenv("KYC_PROVIDER","sandbox"),"status":"VERIFIED"}}

@app.get("/driver/me")
def driver_me(authorization:Optional[str]=Header(None)): return driver(authorization)

@app.put("/driver/me")
def driver_update(x:ProfileDriver,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn()
    c.execute("""UPDATE drivers SET name=?,email=?,vehicle=?,plate=?,vehicle_type=?,capacity_kg=?,volume_m3=? WHERE id=?""",
              (x.name,x.email,x.vehicle,x.plate,x.vehicle_type,x.capacity_kg,x.volume_m3,d["id"]))
    c.commit(); r=c.execute("SELECT * FROM drivers WHERE id=?",(d["id"],)).fetchone(); c.close(); return dict(r)

@app.post("/driver/online")
def driver_online(x:ToggleIn,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn(); c.execute("UPDATE drivers SET online=? WHERE id=?",(int(x.online),d["id"])); c.commit(); c.close(); return {"online":x.online}

@app.post("/driver/documents",status_code=201)
def driver_document(x:DocumentIn,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn(); cur=c.execute("INSERT INTO driver_documents(driver_id,doc_type,number,status,expires_at,created_at) VALUES(?,?,?,?,?,?)",
                                                     (d["id"],x.doc_type,x.number,"VERIFIED",x.expires_at,now())); c.commit(); c.close(); return {"id":cur.lastrowid,"status":"VERIFIED"}

@app.get("/driver/documents")
def driver_documents(authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn(); r=c.execute("SELECT * FROM driver_documents WHERE driver_id=? ORDER BY id DESC",(d["id"],)).fetchall(); c.close(); return {"items":rows(r)}

@app.get("/driver/dashboard")
def driver_dashboard(authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn()
    available=c.execute("""SELECT COUNT(*) n FROM orders o WHERE o.status='RECEIVING_OFFERS'
      AND NOT EXISTS(SELECT 1 FROM offers f WHERE f.order_id=o.id AND f.driver_id=?)""",(d["id"],)).fetchone()["n"]
    active=c.execute("SELECT COUNT(*) n FROM orders WHERE assigned_driver_id=? AND status NOT IN('COMPLETED','CANCELLED')",(d["id"],)).fetchone()["n"]
    unread=c.execute("SELECT COUNT(*) n FROM notifications WHERE owner_type='driver' AND owner_id=? AND read=0",(d["id"],)).fetchone()["n"]
    c.close(); return {"available":available,"active":active,"unread":unread,"balance":d["balance"],"rating":d["rating"],"online":bool(d["online"])}

@app.get("/driver/orders/available")
def driver_available(authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn()
    r=c.execute("""SELECT o.*,u.name client_name,u.company client_company,
      EXISTS(SELECT 1 FROM offers f WHERE f.order_id=o.id AND f.driver_id=?) my_offer
      FROM orders o JOIN users u ON u.id=o.user_id
      WHERE o.status='RECEIVING_OFFERS' ORDER BY o.urgent DESC,o.id DESC""",(d["id"],)).fetchall(); c.close(); return {"items":rows(r)}

@app.get("/driver/orders/active")
def driver_active(authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn()
    r=c.execute("""SELECT o.*,u.name client_name FROM orders o JOIN users u ON u.id=o.user_id
                   WHERE o.assigned_driver_id=? AND o.status NOT IN('COMPLETED','CANCELLED') ORDER BY o.id DESC""",(d["id"],)).fetchall(); c.close(); return {"items":rows(r)}

@app.get("/driver/orders/history")
def driver_history(authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn()
    r=c.execute("SELECT * FROM orders WHERE assigned_driver_id=? AND status IN('COMPLETED','CANCELLED') ORDER BY id DESC",(d["id"],)).fetchall(); c.close(); return {"items":rows(r)}

@app.get("/driver/orders/{oid}")
def driver_order(oid:int,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn()
    o=c.execute("""SELECT o.*,u.name client_name,u.company client_company,u.phone client_phone
                   FROM orders o JOIN users u ON u.id=o.user_id WHERE o.id=?""",(oid,)).fetchone()
    if not o: c.close(); raise HTTPException(404,"Заказ не найден")
    data=dict(o)
    data["my_offer"]=dict(c.execute("SELECT * FROM offers WHERE order_id=? AND driver_id=?",(oid,d["id"])).fetchone() or {})
    data["assigned_to_me"]=o["assigned_driver_id"]==d["id"]
    data["can_offer"]=o["status"]=="RECEIVING_OFFERS"
    data["history"]=rows(c.execute("SELECT * FROM status_history WHERE order_id=? ORDER BY id",(oid,)).fetchall())
    c.close(); return data

@app.post("/driver/orders/{oid}/offers",status_code=201)
def driver_offer(oid:int,x:OfferIn,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn(); o=c.execute("SELECT * FROM orders WHERE id=? AND status='RECEIVING_OFFERS'",(oid,)).fetchone()
    if not o: c.close(); raise HTTPException(409,"Заказ уже недоступен")
    existing=c.execute("SELECT id FROM offers WHERE order_id=? AND driver_id=?",(oid,d["id"])).fetchone()
    if existing:
        c.execute("UPDATE offers SET price=?,eta_days=?,comment=?,created_at=? WHERE id=?",(x.price,x.eta_days,x.comment,now(),existing["id"]))
        offer_id=existing["id"]
    else:
        cur=c.execute("""INSERT INTO offers(order_id,driver_id,driver_name,price,rating,eta_days,vehicle,comment,created_at)
                         VALUES(?,?,?,?,?,?,?,?,?)""",(oid,d["id"],d["name"],x.price,d["rating"],x.eta_days,d["vehicle"],x.comment,now()))
        offer_id=cur.lastrowid
    notify(c,"client",o["user_id"],"Новое предложение",f"{d['name']}: {x.price:.0f} ₽","NEW_OFFER")
    c.commit(); c.close(); return {"id":offer_id,"status":"PENDING"}

ALLOWED={
 "CONFIRMED":["DRIVER_TO_PICKUP"],
 "DRIVER_SELECTED":["DRIVER_TO_PICKUP"],
 "DRIVER_TO_PICKUP":["DRIVER_AT_PICKUP"],
 "DRIVER_AT_PICKUP":["CARGO_LOADED"],
 "CARGO_LOADED":["IN_TRANSIT","AT_WAREHOUSE"],
 "AT_WAREHOUSE":["IN_TRANSIT"],
 "IN_TRANSIT":["AT_DESTINATION"],
 "AT_DESTINATION":["DELIVERED"]
}
@app.post("/driver/orders/{oid}/status")
def driver_status(oid:int,x:StatusIn,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn(); o=c.execute("SELECT * FROM orders WHERE id=? AND assigned_driver_id=?",(oid,d["id"])).fetchone()
    if not o: c.close(); raise HTTPException(403,"Заказ не назначен вам")
    if x.status not in ALLOWED.get(o["status"],[]): c.close(); raise HTTPException(409,f"Недопустимый переход {o['status']} → {x.status}")
    c.execute("UPDATE orders SET status=?,updated_at=? WHERE id=?",(x.status,now(),oid))
    history(c,oid,x.status,x.note or "Статус обновлён водителем","driver",d["id"])
    notify(c,"client",o["user_id"],"Статус перевозки изменён",f"Заказ #{oid}: {x.status}","STATUS_CHANGED")
    c.commit(); c.close(); return {"ok":True,"status":x.status}

@app.get("/driver/orders/{oid}/messages")
def driver_messages(oid:int,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn(); o=c.execute("SELECT 1 FROM orders WHERE id=? AND assigned_driver_id=?",(oid,d["id"])).fetchone()
    if not o: c.close(); raise HTTPException(403,"Чат доступен после назначения")
    c.execute("UPDATE messages SET read=1 WHERE order_id=? AND sender_type='client'",(oid,))
    r=c.execute("SELECT * FROM messages WHERE order_id=? ORDER BY id",(oid,)).fetchall(); c.commit(); c.close(); return {"items":rows(r)}

@app.post("/driver/orders/{oid}/messages",status_code=201)
def driver_send(oid:int,x:MessageIn,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn(); o=c.execute("SELECT * FROM orders WHERE id=? AND assigned_driver_id=?",(oid,d["id"])).fetchone()
    if not o: c.close(); raise HTTPException(403,"Чат доступен после назначения")
    c.execute("INSERT INTO messages(order_id,sender_type,sender_id,text,created_at) VALUES(?,?,?,?,?)",(oid,"driver",d["id"],x.text.strip(),now()))
    notify(c,"client",o["user_id"],"Сообщение от водителя",f"Заказ #{oid}","MESSAGE")
    c.commit(); c.close(); return {"ok":True}

@app.get("/driver/notifications")
def driver_notifications(authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn()
    r=c.execute("SELECT * FROM notifications WHERE owner_type='driver' AND owner_id=? ORDER BY id DESC LIMIT 100",(d["id"],)).fetchall()
    c.execute("UPDATE notifications SET read=1 WHERE owner_type='driver' AND owner_id=?",(d["id"],)); c.commit(); c.close(); return {"items":rows(r)}

@app.get("/driver/earnings")
def driver_earnings(authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn()
    gross=c.execute("SELECT COALESCE(SUM(price),0) s FROM orders WHERE assigned_driver_id=? AND status='COMPLETED'",(d["id"],)).fetchone()["s"]
    completed=c.execute("SELECT COUNT(*) n FROM orders WHERE assigned_driver_id=? AND status='COMPLETED'",(d["id"],)).fetchone()["n"]
    c.close(); return {"gross":gross,"commission":round(gross*.12,2),"net":round(gross*.88,2),"balance":d["balance"],"completed":completed}

@app.post("/driver/orders/{oid}/incident",status_code=201)
def driver_incident(oid:int,x:IncidentIn,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn()
    cur=c.execute("INSERT INTO incidents(order_id,reporter_type,reporter_id,category,description,created_at) VALUES(?,?,?,?,?,?)",
                  (oid,"driver",d["id"],x.category,x.description,now()))
    c.commit(); c.close(); return {"id":cur.lastrowid,"status":"OPEN"}

@app.post("/driver/support",status_code=201)
def driver_support(x:TicketIn,authorization:Optional[str]=Header(None)):
    d=driver(authorization); c=conn(); cur=c.execute("INSERT INTO support_tickets(owner_type,owner_id,subject,message,created_at) VALUES(?,?,?,?,?)",("driver",d["id"],x.subject,x.message,now())); c.commit(); c.close(); return {"id":cur.lastrowid}
