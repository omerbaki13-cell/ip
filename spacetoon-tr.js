// Spacetoon Türkiye - Nuvio local scraper
// Site: https://spacetoon.com.tr/tr/

// boncuk.m3u içindeki spacetoongo girişinden alındı
var STREAM_URL = "https://live-tr-next.spacetoongo.com/ST_TR_NEXT/hls/h7qefeiwfbjn1.m3u8";

var HEADERS = {
  "User-Agent": "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36",
  "Referer": "https://spacetoongo.com/",
  "Origin": "https://spacetoongo.com"
};

function getStreams(tmdbId, mediaType, seasonNum, episodeNum) {
  return new Promise(function (resolve) {
    if (!STREAM_URL) {
      console.log("[Spacetoon] STREAM_URL boş. Dosyanın üstüne m3u8 linkini yaz.");
      return resolve([]);
    }
    resolve([
      {
        name: "Spacetoon TR",
        title: "Spacetoon Türkiye - Canlı",
        url: STREAM_URL,
        quality: "Auto",
        headers: HEADERS,
        provider: "spacetoon-tr"
      }
    ]);
  });
}

module.exports = { getStreams: getStreams };
