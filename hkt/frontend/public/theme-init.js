/*
 * Áp theme từ cache TRƯỚC khi React render — tránh nháy màn hình trắng.
 * Tách khỏi index.html để CSP không cần nới lỏng `script-src` với inline script.
 */
(function () {
  try {
    var t = localStorage.getItem('act_theme');
    if (t === 'ascend-clean' || t === 'midnight-rail' || t === 'bento-studio') {
      document.documentElement.dataset.theme = t;
    }
  } catch (e) {
    /* private mode — dùng theme mặc định */
  }
})();
