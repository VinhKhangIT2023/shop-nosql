(() => {
  'use strict';
  const app=document.getElementById('checkout-app');if(!app)return;const U=window.PurchaseUI,$=id=>document.getElementById(id);
  let data={recipient:{name:'',phone:'',address:''},quote:null,attempt:null,created:null},createdItems=[],busy=false,ready=false,paymentReady=false,paymentMode='UNAVAILABLE',timer;
  const say=text=>$('checkout-status').textContent=text;
  function recipient(){return {name:$('recipient-name').value,phone:$('recipient-phone').value,address:$('recipient-address').value};}
  function applyOrder(order,paymentUrl=null){if(Array.isArray(order.items)&&order.items.length)createdItems=order.items;data.created={order_id:order.order_id,amount_vnd:order.amount_vnd,expires_at:order.expires_at,payment_state:order.payment_state,fulfillment_state:order.fulfillment_state,payment_url:paymentUrl};}
  async function persist(){clearTimeout(timer);data.recipient=recipient();await U.save('checkout',data);$('checkout-draft-status').textContent=U.isDirty()?'Có thông tin chưa được giữ.':'Đã giữ tạm trong phiên web này.';}
  U.setFlush(async()=>{if(busy&&!data.attempt)throw new U.ApiError('BUSY','Chờ thao tác xác nhận đang xử lý.');await persist();});
  function updateSteps(){
    const s1=$('step-cart'),s2=$('step-checkout'),s3=$('step-payment');if(!s1||!s2||!s3)return;
    const set=(el,cls,num)=>{el.classList.remove('is-done','is-current');if(cls)el.classList.add(cls);const n=el.querySelector('.step-num');if(n)n.textContent=num;};
    if(!data.created){set(s1,'is-done','✓');set(s2,'is-current','2');set(s3,'','3');}
    else if(data.created.payment_state==='SUCCEEDED'){set(s1,'is-done','✓');set(s2,'is-done','✓');set(s3,'is-done','✓');}
    else{set(s1,'is-done','✓');set(s2,'is-done','✓');set(s3,'is-current','3');}
  }
  function controls(){
    const hasCreated=!!data.created;
    const isPending=hasCreated&&data.created.payment_state==='PENDING';
    const isPaid=hasCreated&&data.created.payment_state==='SUCCEEDED';
    $('checkout-preview').hidden=hasCreated;
    $('checkout-preview').disabled=busy||!ready||!!data.attempt||hasCreated;
    $('checkout-confirm').hidden=hasCreated;
    $('checkout-confirm').disabled=busy||!ready||hasCreated||(!data.attempt&&(!data.quote||!paymentReady));
    $('checkout-confirm').textContent=data.attempt?'Kiểm lại yêu cầu đã gửi':'Xác nhận tạo đơn demo';
    for(const el of document.querySelectorAll('[data-recipient]'))el.readOnly=busy||!!data.attempt||hasCreated;
    $('checkout-check-payment')&&($('checkout-check-payment').disabled=busy||!ready);
    $('checkout-payment').hidden=!isPending;
    $('checkout-payment').disabled=busy||!ready;
    $('checkout-payment').textContent=paymentMode==='LOCAL_DEMO'?'Xác nhận thanh toán demo':data.created?.payment_url?'Tiếp tục thanh toán VNPAY sandbox':'Xác nhận thanh toán demo';
    if($('checkout-cancel')){$('checkout-cancel').hidden=!isPending;$('checkout-cancel').disabled=busy||!ready;}
    $('checkout-new').hidden=!hasCreated||isPending&&false;
    $('checkout-new').disabled=busy||!ready;
    updateSteps();
  }
  function render(){
    const lines=$('checkout-lines');lines.replaceChildren();
    const displayItems=createdItems.length?createdItems:(data.quote?.items||[]);
    if(displayItems.length){
      for(const line of displayItems){
        const row=U.node('article','','checkout-line');const link=U.node('a',line.title);link.href='/products/'+encodeURIComponent(line.product_id);
        row.append(link,U.node('p',line.quantity+' × '+U.money(line.unit_price_vnd)),U.node('strong',U.money(line.line_total_vnd)));lines.append(row);
      }
    }
    if(data.created){
      $('checkout-total').textContent=U.money(data.created.amount_vnd);
      $('checkout-price-context').textContent=data.created.payment_state==='SUCCEEDED'?'Đơn hàng đã thanh toán thành công.':data.created.payment_state==='CANCELLED'?'Đơn hàng đã hủy giữ hàng.':'Đơn đã khóa giá. Bạn có thể thanh toán ngay hoặc hủy đơn để sửa lại thông tin.';
    }else if(data.quote){
      $('checkout-total').textContent=U.money(data.quote.total_vnd);
      $('checkout-price-context').textContent=data.quote.valid_until?'Giá quy đổi có hiệu lực tới '+U.date(data.quote.valid_until)+'. Giá và hàng được kiểm lại khi tạo đơn.':'Giá VND ấn định. Bản xem trước chưa giữ hàng; giá và hàng được kiểm lại khi tạo đơn.';
    }else{
      $('checkout-total').textContent='Chưa có bản xem trước';
      $('checkout-price-context').textContent='Bấm Xem trước đơn để kiểm toàn bộ giỏ và giá hiện tại.';
    }
    $('checkout-order').replaceChildren();
    if(data.created){
      const order=data.created,paid=order.payment_state==='SUCCEEDED',cancelled=order.payment_state==='CANCELLED',link=U.node('a','Xem chi tiết đơn hàng','button button-secondary');
      link.href='/account/orders/'+encodeURIComponent(order.order_id);
      if(paid){
        const receipt=U.node('section','','notice payment-success');receipt.setAttribute('role','status');receipt.setAttribute('aria-live','polite');
        receipt.append(U.node('h2','Thanh toán demo thành công'),U.node('p','Hệ thống đã xác nhận thanh toán cho đơn '+order.order_id+'.'),U.node('strong',U.money(order.amount_vnd)));
        $('checkout-order').append(receipt,link);
      }else if(cancelled){
        const receipt=U.node('section','','notice');
        receipt.append(U.node('h2','Đã hủy đơn hàng'),U.node('p','Đơn '+order.order_id+' đã được hủy giữ hàng.'));
        $('checkout-order').append(receipt,link);
      }else{
        $('checkout-order').append(U.node('h2','Đơn chờ thanh toán'),U.node('p','Mã đơn: '+order.order_id),U.node('p','Hạn giữ hàng: '+U.date(order.expires_at)),link);
      }
    }
    controls();
  }
  async function readiness(){
    try{await U.verify();const answer=await U.api('/api/payments/readiness');await U.verify();paymentReady=answer.ready===true;paymentMode=answer.mode||'UNAVAILABLE';if(paymentMode==='LOCAL_DEMO'&&data.created)data.created.payment_url=null;}catch{paymentReady=false;paymentMode='UNAVAILABLE';}
    $('checkout-payment-status').textContent=paymentReady?(paymentMode==='LOCAL_DEMO'?'Xác nhận thanh toán mô phỏng sẵn sàng.':'Thanh toán VNPAY sandbox sẵn sàng.'):'Thanh toán tạm chưa sẵn sàng. Bạn có thể xem trước giỏ; chưa thể tạo đơn mới.';controls();
  }
  async function preview(){
    if(busy||!ready||data.attempt||data.created)return;busy=true;data.quote=null;render();
    try{await persist();await U.verify();const cart=await U.api('/api/cart');await U.verify();if(!cart.ready)throw new U.ApiError('CART_NOT_READY','Giỏ có dòng cần sửa hoặc chưa có giá hợp lệ. Quay lại giỏ để kiểm.');
      data.quote=await U.api('/api/checkouts/preview','POST',{cart_version:U.number(cart.cart_version)});await U.verify();await persist();say('Đã kiểm toàn bộ giỏ và giá. Kiểm tra lại thông tin nhận hàng rồi bấm Xác nhận tạo đơn.');
    }catch(e){data.quote=null;say(e.message);}finally{busy=false;render();}
  }
  function validate(){
    let first=null;const values=recipient();for(const [key,max] of [['name',120],['phone',32],['address',1000]]){const el=$('recipient-'+key),value=values[key];let error=!value.trim()?'Vui lòng nhập thông tin.':[...value].length>max?'Tối đa '+max+' ký tự.':/[\u0000-\u001f\u007f-\u009f]/.test(value)?'Thông tin không được chứa ký tự điều khiển hoặc xuống dòng.':key==='phone'&&(!/^[0-9+(). -]+$/.test(value)||!/[0-9]/.test(value))?'Điện thoại gồm chữ số, +, (), dấu chấm, gạch nối hoặc khoảng trắng.':'';el.setAttribute('aria-invalid',String(!!error));$('recipient-'+key+'-error').textContent=error;if(error&&!first)first=el;}first?.focus();return !first;
  }
  const refused=['INVALID_CHECKOUT_INPUT','CART_CHANGED','PRICE_CHANGED','STOCK_SHORTAGE','PRODUCT_UNAVAILABLE','PRICE_UNAVAILABLE','CART_EMPTY','CART_VERSION_LIMIT','CATALOG_UNAVAILABLE','PAYMENT_NOT_CONFIGURED'];
  $('checkout-form').addEventListener('submit',async event=>{
    event.preventDefault();if(busy||!ready||data.created||(!data.attempt&&(!data.quote||!paymentReady||!validate())))return;busy=true;controls();let dispatched=false;
    try{await U.verify();if(!data.attempt)data.attempt=JSON.stringify({quote_id:data.quote.quote_id,cart_version:U.number(data.quote.cart_version),recipient_name:$('recipient-name').value,recipient_phone:$('recipient-phone').value,recipient_address:$('recipient-address').value,checkout_key:crypto.randomUUID()});
      if(data.quote?.items?.length)createdItems=data.quote.items;
      await persist();dispatched=true;const order=await U.api('/api/checkouts','POST',data.attempt);await U.verify();
      window.dispatchEvent(new CustomEvent('cart:updated',{detail:{itemCount:0}}));
      data.created={order_id:order.order_id,amount_vnd:order.amount_vnd,expires_at:order.expires_at,payment_state:order.payment_state,fulfillment_state:order.fulfillment_state,payment_url:order.payment_url||null};data.attempt=null;data.quote=null;await persist();
      say('Đơn đã được tạo và giữ hàng trong 15 phút. Bấm “Xác nhận thanh toán demo” để hoàn tất.');
    }catch(e){
      if(dispatched&&refused.includes(e.code)){data.attempt=null;data.quote=null;await persist().catch(()=>{});say(e.message+' Giữ thông tin nhận hàng; lấy bản xem trước mới để kiểm và tự xác nhận lại.');}
      else say(e.message+(data.attempt?' Yêu cầu đã giữ nguyên; không lấy quote hoặc mã mới. Bấm kiểm lại chủ động hoặc xem Đơn của tôi.':''));
    }finally{busy=false;render();}
  });
  $('checkout-preview').addEventListener('click',preview);$('checkout-check-payment')?.addEventListener('click',readiness);
  $('checkout-cancel')?.addEventListener('click',async()=>{
    if(busy||!ready||!data.created||data.created.payment_state!=='PENDING')return;
    const ok=window.ShopUI?await window.ShopUI.confirm({title:'Hủy đơn & quay lại sửa',message:'Hủy đơn hàng đang chờ thanh toán này và đưa sản phẩm trở lại giỏ hàng để bạn chỉnh sửa thông tin?',confirmText:'Hủy đơn & sửa lại',cancelText:'Giữ đơn',tone:'danger'}):confirm('Hủy đơn này và đưa sản phẩm trở lại giỏ hàng?');
    if(!ok)return;
    busy=true;controls();
    try{
      await U.verify();
      const oid=data.created.order_id;
      await U.api('/api/orders/'+encodeURIComponent(oid)+'/cancel','POST',{});
      await U.verify();
      await U.api('/api/orders/'+encodeURIComponent(oid)+'/re-add-to-cart','POST',{operation_key:crypto.randomUUID()});
      await U.verify();
      data={recipient:recipient(),quote:null,attempt:null,created:null};createdItems=[];
      await persist();
      window.dispatchEvent(new CustomEvent('cart:updated'));
      window.ShopUI?.toast('Đã hủy đơn và khôi phục sản phẩm vào giỏ hàng để bạn chỉnh sửa.', 'success');
      say('Đã hủy đơn và đưa sản phẩm về giỏ. Bạn có thể sửa thông tin nhận hàng và xem trước lại.');
      busy=false;
      await preview();
    }catch(e){
      busy=false;say(e.message);render();
    }
  });
  $('checkout-new').addEventListener('click',async()=>{if(busy||!ready||!data.created)return;const ok=window.ShopUI?await window.ShopUI.confirm({title:'Tạo đơn mới',message:'Bắt đầu một đơn hàng mới? Đơn hiện tại vẫn được lưu trong Đơn của tôi.',confirmText:'Tiếp tục',cancelText:'Ở lại',tone:'primary'}):confirm('Bắt đầu xem trước một đơn khác? Đơn đã tạo vẫn nằm trong Đơn của tôi.');if(!ok)return;data={recipient:recipient(),quote:null,attempt:null,created:null};createdItems=[];try{await persist();render();say('Chưa có bản xác nhận mới. Bấm xem trước để kiểm giỏ hiện tại.');}catch(e){say(e.message);}});
  $('checkout-payment').addEventListener('click',async()=>{if(busy||!data.created)return;busy=true;controls();let dispatched=false;try{await U.verify();const result=await U.api('/api/orders/'+encodeURIComponent(data.created.order_id));await U.verify();if(result.payment_url){location.assign(U.paymentUrl(result.payment_url));return;}if(paymentMode!=='LOCAL_DEMO')throw new U.ApiError('NO_PAYMENT_URL','Đơn vẫn được giữ. Phương thức thanh toán chưa sẵn sàng; kiểm tra trạng thái đơn.');dispatched=true;const paid=await U.api('/api/orders/'+encodeURIComponent(data.created.order_id)+'/demo-payment','POST',{});if(paid.payment_state!=='SUCCEEDED')throw new U.ApiError('PAYMENT_NOT_CONFIRMED','Hệ thống chưa xác nhận thanh toán. Hãy tải lại trạng thái đơn.');applyOrder(paid);window.dispatchEvent(new CustomEvent('cart:updated',{detail:{itemCount:0}}));await persist().catch(()=>{});render();window.ShopUI?.toast('Thanh toán đơn hàng thành công!','success');say('Thanh toán demo thành công. Tồn kho và giỏ hàng đã được cập nhật.');}catch(e){say(e.message+(dispatched?' Yêu cầu có thể đã được xử lý; tải lại trạng thái đơn để đối chiếu, không bấm xác nhận lần nữa.':''));}finally{busy=false;controls();}});
  for(const el of document.querySelectorAll('[data-recipient]'))el.addEventListener('input',()=>{U.markDirty();$('checkout-draft-status').textContent='Có thông tin chưa được giữ.';clearTimeout(timer);timer=setTimeout(()=>persist().catch(e=>say(e.message)),300);});
  addEventListener('purchase:cleared',e=>{ready=false;data={recipient:{name:'',phone:'',address:''},quote:null,attempt:null,created:null};createdItems=[];for(const el of document.querySelectorAll('[data-recipient]'))el.value='';render();say(e.detail+' Đăng nhập lại và đối chiếu Đơn của tôi trước khi tạo yêu cầu khác.');});
  U.init().then(async entries=>{if(entries.checkout)data=entries.checkout;for(const key of ['name','phone','address'])$('recipient-'+key).value=data.recipient[key];ready=true;
    if(data.attempt)say('Có yêu cầu tạo đơn chưa rõ kết quả. Giữ nguyên mã và nội dung; chỉ kiểm lại chủ động, không tự gửi.');
    else if(data.created)say('Đang xem đơn đã ghi nhận trong phiên.');
    else if(data.quote){try{const cart=await U.api('/api/cart');await U.verify();if(cart.cart_version!==data.quote.cart_version||cart.generation_id!==data.quote.generation_id||!cart.ready||data.quote.valid_until&&Date.parse(data.quote.valid_until)<Date.now())data.quote=null;say('Đã kiểm giỏ hiện tại; giá và hàng vẫn được kiểm lại khi tạo đơn.');await persist();}catch(e){data.quote=null;say(e.message);}}
    if(data.created){try{await U.verify();const result=await U.api('/api/orders/'+encodeURIComponent(data.created.order_id));await U.verify();applyOrder(result.order,result.payment_url);}catch(e){say('Chưa tải được trạng thái mới nhất của đơn. Mở Đơn của tôi để đối chiếu. '+e.message);}}
    render();await readiness();
  }).catch(e=>say(e.message));
})();
