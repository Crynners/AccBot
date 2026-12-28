// Picks the visitor's language (old #cs links, saved choice, browser) and redirects to /<lang>/.
// A file, not an inline script, so the Content Security Policy allows it.
(function () {
  var L = document.querySelector('script[data-langs]').getAttribute('data-langs').split(',');
  var h = location.hash.slice(1);
  var s = null;
  try { s = localStorage.getItem('accbot-lang'); } catch (e) { /* storage blocked: use the browser language */ }
  var c = [h, s].concat(navigator.languages || [navigator.language]);
  var l = 'en';
  for (var i = 0; i < c.length; i++) {
    var x = (c[i] || '').toLowerCase().split('-')[0];
    if (L.indexOf(x) >= 0) { l = x; break; }
  }
  var keep = h && L.indexOf(h) < 0 ? '#' + h : '';
  location.replace('/' + l + '/' + keep);
})();
