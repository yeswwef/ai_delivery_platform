(function () {
  function check() {
    try {
      var m = document.cookie.match(/(?:^|; )token=([^;]*)/);
      if (!m) return;
      var payload = JSON.parse(decodeURIComponent(escape(atob(m[1].split('.')[1].replace(/-/g, '+').replace(/_/g, '/')))));
      if (payload.role === 'PLATFORM_ADMIN' && location.pathname === '/') {
        location.replace('/platform/');
      }
    } catch (e) { /* ignore */ }
  }
  check();
  setInterval(check, 700);
})();
