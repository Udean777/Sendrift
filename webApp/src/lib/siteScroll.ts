import { animate, inView, scroll, springValue, stagger } from 'motion';

function setupScrollSpy(nav: HTMLElement): () => void {
  const links = Array.from(nav.querySelectorAll<HTMLAnchorElement>('a[href^="#"]'));
  if (!links.length) return () => {};

  const entries = links
    .map((link) => {
      const id = link.getAttribute('href')?.slice(1);
      const section = id ? document.getElementById(id) : null;
      return section ? { link, section } : null;
    })
    .filter((item): item is { link: HTMLAnchorElement; section: HTMLElement } => item !== null);

  if (!entries.length) return () => {};

  const pill = document.createElement('span');
  pill.className = 'sr-scrollspy-pill';
  pill.setAttribute('aria-hidden', 'true');
  nav.prepend(pill);

  let activeLink: HTMLAnchorElement | null = null;
  let pillAnim: ReturnType<typeof animate> | null = null;

  const movePill = (link: HTMLAnchorElement, immediate = false) => {
    const isVertical = getComputedStyle(nav).flexDirection === 'column';
    const navRect = nav.getBoundingClientRect();
    const linkRect = link.getBoundingClientRect();
    const left = linkRect.left - navRect.left + nav.scrollLeft;
    const top = linkRect.top - navRect.top + nav.scrollTop;

    const target = isVertical
      ? { x: 0, y: top + 8, width: 3, height: Math.max(20, linkRect.height - 16), opacity: 1 }
      : { x: left, y: linkRect.bottom - navRect.top - 2, width: linkRect.width, height: 2.5, opacity: 1 };

    pillAnim?.stop();
    if (immediate) {
      pill.style.transform = `translate3d(${target.x}px, ${target.y}px, 0)`;
      pill.style.width = `${target.width}px`;
      pill.style.height = `${target.height}px`;
      pill.style.opacity = '1';
      return;
    }

    pillAnim = animate(pill, target, { type: 'spring', stiffness: 360, damping: 34 });
  };

  const setActive = (link: HTMLAnchorElement, immediate = false) => {
    if (link === activeLink && !immediate) return;
    activeLink?.removeAttribute('data-active');
    activeLink = link;
    activeLink.setAttribute('data-active', 'true');
    movePill(link, immediate);
  };

  const resolveActiveFromScroll = (): HTMLAnchorElement => {
    const atBottom = window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 24;
    if (atBottom) return entries[entries.length - 1].link;

    const threshold = Math.min(200, window.innerHeight * 0.28);
    let current = entries[0].link;
    for (const { link, section } of entries) {
      if (section.getBoundingClientRect().top <= threshold) {
        current = link;
      } else {
        break;
      }
    }
    return current;
  };

  setActive(resolveActiveFromScroll(), true);

  let clickLock = false;
  let lockTimer = 0;
  let scrollFrame = 0;

  const releaseClickLock = () => {
    clickLock = false;
    window.clearTimeout(lockTimer);
    lockTimer = 0;
  };

  const onScroll = () => {
    if (clickLock || scrollFrame) return;
    scrollFrame = requestAnimationFrame(() => {
      scrollFrame = 0;
      if (!clickLock) setActive(resolveActiveFromScroll());
    });
  };

  const controller = new AbortController();
  const { signal } = controller;

  for (const { link } of entries) {
    link.addEventListener(
      'click',
      () => {
        clickLock = true;
        window.clearTimeout(lockTimer);
        setActive(link);
        lockTimer = window.setTimeout(releaseClickLock, 850);
      },
      { signal },
    );
  }

  window.addEventListener('scroll', onScroll, { passive: true, signal });
  window.addEventListener('scrollend', releaseClickLock, { passive: true, signal });
  window.addEventListener('wheel', releaseClickLock, { passive: true, signal });
  window.addEventListener('touchstart', releaseClickLock, { passive: true, signal });
  window.addEventListener(
    'resize',
    () => {
      if (activeLink) movePill(activeLink, true);
    },
    { signal },
  );

  return () => {
    controller.abort();
    releaseClickLock();
    cancelAnimationFrame(scrollFrame);
    pillAnim?.stop();
    activeLink?.removeAttribute('data-active');
    pill.remove();
  };
}

function initSiteScroll(): () => void {
  const cleanups: Array<() => void> = [];

  // 1. Universal spring-smoothed reading progress trail
  const trail = document.querySelector<HTMLElement>('.reading-trail');
  if (trail) {
    const position = springValue<number>(0, { stiffness: 200, damping: 28 });
    position.on('change', (value) => {
      const clamped = Math.min(1, Math.max(0, value));
      trail.style.transform = `translateX(${100 * (clamped - 1)}%)`;
    });
    const stopReading = scroll((progress) => position.set(progress));
    cleanups.push(() => {
      stopReading();
      position.destroy();
      trail.style.removeProperty('transform');
    });
  }

  // 2. Cosmic space backdrop parallax (stars and orbital arcs; astronaut floats independently)
  const backdrop = document.querySelector<HTMLElement>('[data-space-backdrop]');
  if (backdrop && document.documentElement.dataset.effects !== 'light') {
    const stars = backdrop.querySelector<HTMLElement>('[data-space-stars]');
    const orbits = backdrop.querySelector<SVGSVGElement>('[data-space-orbits]');

    const depth = springValue<number>(0, { stiffness: 105, damping: 24 });
    depth.on('change', (value) => {
      if (document.documentElement.dataset.effects === 'light') return;
      if (stars) {
        stars.style.transform = `translate3d(0, ${-value * 44}px, 0)`;
      }
      if (orbits) {
        orbits.style.transform = `translate3d(0, ${-value * 22}px, 0) rotate(${value * 14}deg)`;
      }
    });
    const stopBackdrop = scroll((progress) => {
      if (document.documentElement.dataset.effects !== 'light') depth.set(progress);
    });
    cleanups.push(() => {
      stopBackdrop();
      depth.destroy();
      stars?.style.removeProperty('transform');
      orbits?.style.removeProperty('transform');
    });
  }

  // 3. Staggered entrance for hero / page intro header
  const introTargets = document.querySelectorAll<HTMLElement>(
    'main > .launch > div > *, main > article > header > *, main > section > .guide-intro > *, main > section > header > *',
  );
  if (introTargets.length > 0 && document.documentElement.dataset.effects !== 'light') {
    animate(
      introTargets,
      { opacity: [0.35, 1], y: [14, 0] },
      { duration: 0.48, delay: stagger(0.065), ease: [0.18, 0.82, 0.26, 1] },
    );
  }

  // 4. Universal inView scroll reveals across all public pages
  const revealSelector = [
    'main .sr-spotlight-card',
    'main .flight-plan > div',
    'main [data-reveal]',
    'main details.sr-faq-item',
    'main section > h2',
    'main article section > h2',
  ].join(', ');

  const stopReveal = inView(
    revealSelector,
    (element) => {
      if (document.documentElement.dataset.effects === 'light') return;
      const parent = element.parentElement;
      const siblings = parent
        ? Array.from(parent.children).filter((child) => child.matches(revealSelector))
        : [];
      const siblingIndex = Math.max(0, siblings.indexOf(element));
      const delay = Math.min(siblingIndex, 4) * 0.055;

      animate(
        element,
        { opacity: [0.42, 1], y: [18, 0], scale: [0.985, 1] },
        {
          duration: 0.46,
          delay,
          ease: [0.18, 0.82, 0.26, 1],
        },
      );
    },
    { margin: '0px 0px -4% 0px' },
  );
  cleanups.push(stopReveal);

  // 5. Scroll-spy sliding indicator for sticky section navs
  for (const nav of document.querySelectorAll<HTMLElement>('[data-scrollspy-nav]')) {
    cleanups.push(setupScrollSpy(nav));
  }

  return () => {
    for (const cleanup of cleanups) cleanup();
  };
}

const preference = matchMedia('(prefers-reduced-motion: reduce)');
let stop: (() => void) | undefined;
function configureSiteScroll() {
  stop?.();
  stop = preference.matches ? undefined : initSiteScroll();
}
preference.addEventListener('change', configureSiteScroll);
configureSiteScroll();
