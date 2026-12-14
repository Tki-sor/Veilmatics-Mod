(() => {
  const root = document.documentElement;
  const vm = document.getElementById('vm');
  const tabs = [...vm.querySelectorAll('nav button')];
  const flow = vm.querySelector('#vm-flow');
  const steps = [...flow.querySelectorAll('.vm-step')];
  const search = vm.querySelector('#vm-search');
  const find = vm.querySelector('#vm-find');
  const input = search.querySelector('input');
  const active = () => getComputedStyle(vm).display !== 'none';
  const scheme = matchMedia('(prefers-color-scheme: dark)');
  if (!root.dataset.theme) root.dataset.theme = scheme.matches ? 'dark' : 'light';
  scheme.addEventListener('change', () => {
    try { if (localStorage.getItem('arch-grower-theme')) return; } catch (_) {}
    root.dataset.theme = scheme.matches ? 'dark' : 'light';
  });
  vm.querySelector('#vm-theme').onclick = () => document.getElementById('btnTheme').click();

  function filter() {
    const q = input.value.trim().toLowerCase();
    let count = 0;
    for (const step of steps) {
      step.hidden = ![step.dataset.key, step.textContent].join(' ').toLowerCase().includes(q);
      if (!step.hidden) count++;
    }
    flow.classList.toggle('filtering', !!q);
    vm.querySelector('#vm-results').textContent = !q ? '' :
      count ? '找到 ' + count + ' 个节点' : '没有匹配的节点，试试「铁板」或「水车」。';
  }
  function toggleSearch(show) {
    search.hidden = !show;
    find.setAttribute('aria-expanded', String(show));
    input.value = '';
    filter();
    if (show) input.focus();
  }
  function view(id) {
    toggleSearch(false);
    for (const tab of tabs) {
      const name = tab.getAttribute('aria-controls');
      tab.setAttribute('aria-pressed', String(name === id));
      document.getElementById(name).hidden = name !== id;
    }
    if (active()) window.scrollTo(0, 0);
  }
  tabs.forEach(tab => tab.onclick = () => view(tab.getAttribute('aria-controls')));
  find.onclick = () => {
    const show = search.hidden;
    view(flow.id);
    toggleSearch(show);
  };
  search.querySelector('button').onclick = () => {toggleSearch(false); find.focus()};
  input.oninput = filter;
  input.onkeydown = e => {
    if (e.key === 'Escape') {toggleSearch(false); find.focus()}
    if (e.key === 'Enter') input.blur();
  };
  // Keep desktop canvas keyboard shortcuts from taking over scrolling on phones.
  window.addEventListener('keydown', e => {
    if (!active() || e.target === input) return;
    e.stopPropagation();
    if (e.key === '/' && !e.metaKey && !e.ctrlKey) {
      e.preventDefault();
      if (search.hidden) find.click(); else input.focus();
    }
  });

  function reveal(step) {
    if (!step || !active()) return;
    view(flow.id);
    const card = step.querySelector('details');
    card.open = true;
    card.querySelector('summary').focus({preventScroll:true});
    card.scrollIntoView({block:'start'});
  }
  function deepLink() {
    reveal(steps.find(s => '#' + encodeURIComponent(s.dataset.key) === location.hash));
  }
  vm.querySelectorAll('a[href^="#"]').forEach(link => {
    link.onclick = e => {
      e.preventDefault();
      try {history.replaceState(null, '', link.hash)} catch (_) {}
      deepLink();
    };
  });
  for (const step of steps) {
    const details = step.querySelector('details');
    details.ontoggle = () => {
      if (!active() || flow.hidden) return;
      const hash = '#' + encodeURIComponent(step.dataset.key);
      if (details.open) {
        const rect = details.getBoundingClientRect();
        if (rect.bottom > innerHeight || rect.top < 60) details.scrollIntoView({block:'start'});
      }
      if (details.open || location.hash === hash) {
        try {history.replaceState(null, '', details.open ? hash : location.href.split('#')[0])} catch (_) {}
      }
    };
  }
  vm.classList.add('ready');
  view(flow.id);
  window.addEventListener('hashchange', deepLink);
  deepLink();
})();
