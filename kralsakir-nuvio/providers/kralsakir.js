// Kral Şakir - Nuvio sağlayıcısı (YouTube resmi kanalı)
// Çalışma ortamı: Nuvio QuickJS (fetch var, Node yok)

var CONFIG = {
  // Resmi kanalın @handle'ı. Yanlışsa kanal sayfasındaki adresi buraya yaz.
  CHANNEL_HANDLE: "@KralSakirResmi",
  // Biliyorsan doğrudan UC... kanal kimliğini yaz, handle çözümlemesi atlanır.
  CHANNEL_ID: "",
  // Nuvio'da Kral Şakir dizisinin TMDB kimlikleri (themoviedb.org/tv/XXXX adresindeki sayı).
  TMDB_IDS: [204990, 985103],
  // TMDB_IDS boşsa isimle eşleştirmek için kendi TMDB anahtarını yazabilirsin.
  TMDB_API_KEY: "",
  // true iken eşleşmeyen her sayfada TMDB kimliğini kaynak olarak gösterir (teşhis için). Sorun bitince false yap.
  DEBUG_SHOW_ID: false,
  MAX_PAGES: 40 // her sayfa ~30 video
};

var YT = "https://www.youtube.com/youtubei/v1";
var WEB_CTX = { client: { clientName: "WEB", clientVersion: "2.20250101.00.00", hl: "tr", gl: "TR" } };
var cache = { videos: null };

function post(path, body, headers) {
  return fetch(YT + path + "?prettyPrint=false", {
    method: "POST",
    headers: Object.assign({ "Content-Type": "application/json" }, headers || {}),
    body: JSON.stringify(body)
  }).then(function (r) { return r.json(); });
}

function walk(node, fn) {
  if (!node || typeof node !== "object") return;
  fn(node);
  if (Array.isArray(node)) { for (var i = 0; i < node.length; i++) walk(node[i], fn); return; }
  for (var k in node) walk(node[k], fn);
}

function resolveChannelId() {
  if (CONFIG.CHANNEL_ID) return Promise.resolve(CONFIG.CHANNEL_ID);
  return post("/navigation/resolve_url", {
    context: WEB_CTX,
    url: "https://www.youtube.com/" + CONFIG.CHANNEL_HANDLE
  }).then(function (d) {
    var id = d && d.endpoint && d.endpoint.browseEndpoint && d.endpoint.browseEndpoint.browseId;
    if (!id) throw new Error("Kanal bulunamadı: " + CONFIG.CHANNEL_HANDLE);
    return id;
  });
}

function parseVideos(data, out, state) {
  walk(data, function (n) {
    if (n.videoRenderer && n.videoRenderer.videoId) {
      var v = n.videoRenderer;
      var title = v.title && v.title.runs ? v.title.runs.map(function (r) { return r.text; }).join("") : "";
      var dur = 0;
      var lt = v.lengthText && v.lengthText.simpleText;
      if (lt) { var pp = lt.split(":"); for (var q = 0; q < pp.length; q++) dur = dur * 60 + Number(pp[q]); }
      if (!state.seen[v.videoId]) { state.seen[v.videoId] = 1; out.push({ id: v.videoId, title: title, dur: dur }); }
    }
    if (n.continuationCommand && n.continuationCommand.token) state.token = n.continuationCommand.token;
  });
}

function listVideos() {
  if (cache.videos) return Promise.resolve(cache.videos);
  var out = [], state = { seen: {}, token: null };
  return resolveChannelId().then(function (channelId) {
    // "Videolar" sekmesi
    return post("/browse", { context: WEB_CTX, browseId: channelId, params: "EgZ2aWRlb3PyBgQKAjoA" });
  }).then(function (first) {
    parseVideos(first, out, state);
    var page = 1;
    function next() {
      if (!state.token || page >= CONFIG.MAX_PAGES) return Promise.resolve();
      var t = state.token; state.token = null; page++;
      return post("/browse", { context: WEB_CTX, continuation: t }).then(function (d) {
        parseVideos(d, out, state);
        return next();
      });
    }
    return next();
  }).then(function () {
    out.reverse(); // eskiden yeniye
    cache.videos = out;
    return out;
  });
}

var DEBUG = [];

var CLIENTS = [
  { ua: "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
    ctx: { clientName: "ANDROID_VR", clientVersion: "1.60.19", deviceMake: "Oculus", deviceModel: "Quest 3",
           osName: "Android", osVersion: "12L", androidSdkVersion: 32, hl: "tr", gl: "TR" } },
  { ua: "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)",
    ctx: { clientName: "IOS", clientVersion: "19.45.4", deviceModel: "iPhone16,2",
           osName: "iPhone", osVersion: "18.1.0.22B83", hl: "tr", gl: "TR" } }
];

function tryClient(videoId, c) {
  return post("/player", { context: { client: c.ctx }, videoId: videoId, contentCheckOk: true, racyCheckOk: true },
    { "User-Agent": c.ua }).then(function (d) {
    var res = [];
    var sd = d && d.streamingData;
    var st = d && d.playabilityStatus ? d.playabilityStatus.status + " " + (d.playabilityStatus.reason || "") : "yanıt yok";
    if (!sd) { DEBUG.push(c.ctx.clientName + ": " + st); return res; }
    if (sd.hlsManifestUrl) res.push({ url: sd.hlsManifestUrl, quality: "Auto (HLS)", ua: c.ua });
    (sd.formats || []).forEach(function (f) {
      if (f.url) res.push({ url: f.url, quality: f.qualityLabel || "mp4", ua: c.ua });
    });
    if (!res.length) DEBUG.push(c.ctx.clientName + ": doğrudan bağlantı yok (" + st + ")");
    return res;
  }).catch(function (e) { DEBUG.push(c.ctx.clientName + ": " + (e && e.message ? e.message : e)); return []; });
}

function getPlayable(videoId) {
  var i = 0;
  function next() {
    if (i >= CLIENTS.length) return Promise.resolve([]);
    return tryClient(videoId, CLIENTS[i++]).then(function (r) { return r.length ? r : next(); });
  }
  return next();
}

function tmdb(path) {
  return fetch("https://api.themoviedb.org/3" + path + (path.indexOf("?") > -1 ? "&" : "?") +
    "api_key=" + CONFIG.TMDB_API_KEY + "&language=tr-TR").then(function (r) { return r.json(); });
}

function isKralSakir(tmdbId) {
  if (CONFIG.TMDB_IDS.indexOf(Number(tmdbId)) > -1) return Promise.resolve(true);
  if (!CONFIG.TMDB_API_KEY) return Promise.resolve(false);
  return tmdb("/tv/" + tmdbId).then(function (d) {
    return /kral\s*şakir|king\s*shakir/i.test((d.name || "") + " " + (d.original_name || ""));
  }).catch(function () { return false; });
}

function norm(s) {
  return (s || "").toLowerCase().replace(/[^a-z0-9çğıöşü ]/g, " ").replace(/\s+/g, " ").trim();
}

function pickVideo(videos, tmdbId, season, episode) {
  // 1) TMDB bölüm adıyla eşleştir  2) olmazsa sezon/bölüm sırasına göre tahmin et
  var byName = Promise.resolve(null);
  if (CONFIG.TMDB_API_KEY && season && episode) {
    byName = tmdb("/tv/" + tmdbId + "/season/" + season + "/episode/" + episode).then(function (e) {
      var name = norm(e && e.name);
      if (!name) return null;
      for (var i = 0; i < videos.length; i++) if (norm(videos[i].title).indexOf(name) > -1) return videos[i];
      return null;
    }).catch(function () { return null; });
  }
  return byName.then(function (hit) {
    if (hit) return hit;
    // Başlıkta "Sezon X Bölüm Y" geçiyorsa onu dene
    var re = new RegExp("(?:^|\\D)" + season + "\\.?\\s*sezon.*?" + episode + "\\.?\\s*bölüm", "i");
    for (var i = 0; i < videos.length; i++) if (re.test(videos[i].title)) return videos[i];
    // Son çare: tüm videolar arasında sıralı tahmin (sezon başına ~26 bölüm)
    var idx = ((season || 1) - 1) * 26 + ((episode || 1) - 1);
    return videos[Math.min(idx, videos.length - 1)] || null;
  });
}

function toStream(v, p, label) {
  return {
    name: "Kral Şakir",
    title: label + " • " + p.quality,
    url: p.url,
    quality: p.quality,
    headers: { "User-Agent": p.ua }
  };
}

function diag(msg) {
  return [{ name: "Kral Şakir", title: "⚠ " + msg, url: "https://invalid.local/diag", quality: "diag" }];
}

function getStreams(tmdbId, mediaType, seasonNum, episodeNum) {
  DEBUG = [];
  return isKralSakir(tmdbId).then(function (ok) {
    if (!ok) return CONFIG.DEBUG_SHOW_ID ? diag("Eşleşmedi. Bu sayfanın TMDB kimliği: " + tmdbId + " (" + mediaType + ")") : [];
    return listVideos().then(function (videos) {
      if (!videos.length) return diag("Kanalda video bulunamadı (" + CONFIG.CHANNEL_HANDLE + ")");
      if (mediaType !== "tv") {
        // Film sayfası: kanaldaki en uzun 3 videoyu (tam film olma ihtimali yüksek) seçenek olarak ver
        var longest = videos.slice().sort(function (a, b) { return b.dur - a.dur; }).slice(0, 3);
        return Promise.all(longest.map(function (v) {
          return getPlayable(v.id).then(function (ps) {
            return ps.slice(0, 2).map(function (p) { return toStream(v, p, v.title); });
          });
        })).then(function (lists) {
          var all = [].concat.apply([], lists);
          return all.length ? all : diag("Oynatma bağlantısı alınamadı: " + DEBUG.join(" | "));
        });
      }
      var pick = pickVideo(videos, tmdbId, seasonNum, episodeNum);
      return pick.then(function (v) {
        if (!v) return diag("Bölüm eşleşmedi");
        return getPlayable(v.id).then(function (ps) {
          if (!ps.length) return diag("Oynatma bağlantısı alınamadı: " + DEBUG.join(" | "));
          return ps.map(function (p) { return toStream(v, p, v.title); });
        });
      });
    });
  }).catch(function (e) {
    var m = e && e.message ? e.message : String(e);
    console.log("[KralSakir] hata: " + m);
    return diag("Hata: " + m);
  });
}

if (typeof module !== "undefined" && module.exports) {
  module.exports = { getStreams: getStreams, listVideos: listVideos };
} else {
  global.getStreams = getStreams;
}
