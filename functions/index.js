const { onSchedule } = require('firebase-functions/v2/scheduler');
const { initializeApp } = require('firebase-admin/app');
const { getFirestore, Timestamp, FieldValue } = require('firebase-admin/firestore');
const { getMessaging } = require('firebase-admin/messaging');
initializeApp();
const db=getFirestore();
// Optional FCM mode. Only dispatch active confirmed reservations due within 15 minutes.
exports.remindBookings=onSchedule({schedule:'every 1 minutes',timeZone:'Asia/Ho_Chi_Minh',region:'asia-southeast1',maxInstances:1},async()=>{
  const now=Date.now();
  const due=await db.collection('reservations').where('startsAt','>=',Timestamp.fromMillis(now-900000)).where('startsAt','<=',Timestamp.fromMillis(now)).get();
  for(const item of due.docs){
    const claim=db.collection('reminderDispatch').doc(item.id);
    const b=await db.runTransaction(async tx=>{
      const live=await tx.get(item.ref); const sent=await tx.get(claim);const data=live.data();
      if(!data||data.status!=='confirmed'||sent.exists)return null;
      tx.create(claim,{createdAt:FieldValue.serverTimestamp()});return data;
    });
    if(!b)continue;
    const devices=await db.collection('users').doc(b.userId).collection('devices').get();
    const tokens=[...new Set(devices.docs.map(d=>d.get('token')).filter(t=>typeof t==='string'&&t))];
    try{
      for(let i=0;i<tokens.length;i+=500){
        const chunk=tokens.slice(i,i+500);
        const res=await getMessaging().sendEachForMulticast({tokens:chunk,data:{userId:b.userId,bookingId:item.id,title:'Đã đến giờ nhận bàn!',body:`Bàn ${b.tableId} · ${b.hour}:00. Vui lòng liên hệ nhân viên để nhận bàn.`},android:{priority:'high',ttl:900000}});
        for(let j=0;j<res.responses.length;j++)if(['messaging/registration-token-not-registered','messaging/invalid-registration-token'].includes(res.responses[j].error?.code)){
          await Promise.all(devices.docs.filter(d=>d.get('token')===chunk[j]).map(d=>db.runTransaction(async tx=>{const current=await tx.get(d.ref);if(current.get('token')===chunk[j])tx.delete(d.ref);})));}
      }
      await claim.set({finishedAt:FieldValue.serverTimestamp(),deviceCount:tokens.length},{merge:true});
    }catch(e){console.error('FCM dispatch failed',item.id,e);await claim.set({error:String(e)},{merge:true});}
  }
});
