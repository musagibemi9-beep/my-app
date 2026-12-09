(function(){
  var $ = function(s){ return document.querySelector(s); };
  var RE = /(g\.page\/r\/|writereview|maps\.app\.goo\.gl|google\.[a-z.]+\/maps|goo\.gl\/maps)/i;
  var shortUrl = null;
  var state = { biz:"", url:"", cat:"clinic", color:"#0f766e", thanks:"", cta:"Happy with your visit? Leave us an honest review." };

  var TEMPLATES = {
    clinic: "Hi {name}, thank you for visiting. If you have 60 seconds, would you leave us an honest review on Google? It helps other patients decide. {link}\n\n— {biz} (no obligation at all)",
    salon: "Hi {name}! Thank you for coming in. If you enjoyed it, would you leave us a quick honest Google review? It genuinely helps a small business. {link}\n\n— {biz}",
    restaurant: "Hi {name}, thanks for eating with us! If you enjoyed it, an honest Google review takes 30 seconds and helps us a lot: {link}\n\n— {biz}",
    garage: "Hi {name}, thanks for trusting us with your vehicle. If the job went well, would you leave an honest review? It helps other drivers find us: {link}\n\n— {biz}",
    electronics: "Hi {name}, thanks for shopping with us. If you're happy with your purchase, an honest Google review helps other customers: {link}\n\n— {biz}",
    lawyer: "Hi {name}, thank you for your time today. If you feel comfortable doing so, an honest Google review helps others decide whether to reach out: {link}\n\n— {biz}",
    school: "Hi {name}, thank you for learning with us. If you found it valuable, an honest Google review would help other students find us: {link}\n\n— {biz}",
    hotel: "Hi {name}, thank you for staying with us. If you enjoyed your stay, would you leave an honest Google review? It helps other travellers: {link}\n\n— {biz}",
    gym: "Hi {name}, thanks for training with us! If you're enjoying it, an honest Google review helps other people find the gym: {link}\n\n— {biz}",
    other: "Hi {name}, thank you. If you were happy with us, would you leave an honest Google review? It helps a small business more than you think: {link}\n\n— {biz}"
  };

  function esc(s){ return String(s==null?"":s).replace(/[&<>"']/g, function(c){return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c];}); }
  function validColor(c){ return /^#[0-9a-f]{6}$/i.test(c) ? c : "#0f766e"; }

  function buildQr(url){
    try{
      var qr = qrcode(0, "M");
      qr.addData(url);
      qr.make();
      var m = qr.getModuleCount();
      var cell = Math.max(3, Math.round(260 / m));
      return qr.createSvgTag({cellSize:cell, margin:cell*3, scalable:true, alt:"QR code linking to Google review page"});
    }catch(e){
      return '<div style="padding:20px;color:#b91c1c">Could not render QR for that link. Use your Place ID link instead.</div>';
    }
  }

  function render(){
    var biz = state.biz.trim() || "Your business name";
    var url = state.url.trim();
    var color = validColor(state.color);
    var cta = state.cta.trim() || "Happy with your visit? Leave us an honest review.";
    var thanks = state.thanks.trim();

    $("#pBiz").textContent = biz;
    $("#pBiz").style.color = color;
    $("#pCta").textContent = cta;
    $("#pThanks").textContent = thanks ? "— " + thanks : "";
    $("#pThanks").style.display = thanks ? "block" : "none";
    $("#pSmall").innerHTML = "Scan with your phone camera → tap the Google link.<br>9 out of 10 customers read reviews before choosing.";
    $("#pBiz").dataset.url = url;
    var pUrl = document.getElementById("pUrl");
    if (pUrl) pUrl.textContent = shortUrl || url;

    if (url && RE.test(url)) {
      $("#qr").innerHTML = buildQr(shortUrl || url);
      $("#urlErr").style.display = "none";
    } else {
      $("#qr").innerHTML = '<div style="padding:26px;color:#64748b;font-size:13px;max-width:240px">Paste your Google review link to see the QR code.</div>';
      $("#urlErr").style.display = (url && !RE.test(url)) ? "block" : "none";
    }

    var tpl = (TEMPLATES[state.cat] || TEMPLATES.other)
      .replace(/\{name\}/g, "[customer name]")
      .replace(/\{biz\}/g, biz)
      .replace(/\{link\}/g, shortUrl || url || "[your Google review link]");
    $("#wa").textContent = tpl;
    $("#waLink").href = "https://wa.me/?text=" + encodeURIComponent(tpl);
  }

  function readForm(){
    state.biz = $("#biz").value;
    state.url = $("#url").value;
    state.cat = $("#cat").value;
    state.color = $("#color").value;
    state.thanks = $("#thanks").value;
    state.cta = $("#cta").value;
  }

  var timer = null;
  function onInput(){
    readForm();
    render();
    clearTimeout(timer);
    var url = state.url.trim();
    if (url && RE.test(url) && url.length > 48) {
      timer = setTimeout(function(){ shorten(url); }, 500);
    }
  }

  function shorten(url){
    fetch("/api/tools/shorten", {
      method:"POST", headers:{"content-type":"application/json"},
      body: JSON.stringify({url:url})
    }).then(function(r){ return r.ok ? r.json() : null; }).then(function(d){
      if (d && d.short) {
        shortUrl = d.short;
        var pUrl = document.getElementById("pUrl");
        if (pUrl) pUrl.textContent = d.short;
        if (d.slug) window.__reviewSlug = d.slug;
        $("#shortNote").style.display = "block";
        render();
      }
    }).catch(function(){});
  }

  ["biz","url","cat","color","thanks","cta"].forEach(function(id){
    var el = document.getElementById(id);
    el.addEventListener("input", onInput);
    el.addEventListener("change", onInput);
  });

  $("#generate").addEventListener("click", function(){
    readForm(); render();
    if (!RE.test(state.url)) { $("#url").focus(); $("#urlErr").style.display = state.url ? "block" : "none"; return; }
    document.getElementById("preview").scrollIntoView({behavior:"smooth", block:"start"});
  });

  $("#print").addEventListener("click", function(){ readForm(); render(); window.print(); });

  $("#downloadSvg").addEventListener("click", function(){
    var url = shortUrl || state.url;
    if (!RE.test(url)) { alert("Add your Google review link first."); return; }
    var svg = buildQr(url);
    var blob = new Blob([svg], {type:"image/svg+xml"});
    var a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "google-review-qr.svg";
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(function(){ URL.revokeObjectURL(a.href); }, 3000);
  });

  document.addEventListener("click", function(e){
    var btn = e.target.closest("[data-copy]");
    if (!btn) return;
    var sel = btn.getAttribute("data-copy");
    var text = sel === "#pUrl" ? (shortUrl || state.url) : document.querySelector(sel).textContent;
    if (sel === "#pUrl" && !text) text = "";
    navigator.clipboard.writeText(text).then(function(){
      var old = btn.textContent; btn.textContent = "Copied ✓";
      setTimeout(function(){ btn.textContent = old; }, 1400);
    }).catch(function(){ alert(text); });
  });

  $("#howLink").addEventListener("click", function(e){
    e.preventDefault();
    document.getElementById("how").scrollIntoView({behavior:"smooth"});
  });

  render();
})();
