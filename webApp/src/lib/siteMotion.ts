import { animate, hover, press, stagger } from 'motion';

const preference = matchMedia('(prefers-reduced-motion: reduce)');
const action = 'button:enabled, a[href], summary, [role="button"]:not([aria-disabled="true"])';
const luminous = '.sr-btn-glossy, .sr-btn-glossy-ghost, .sr-spotlight-card';
const snappySpring = { type: 'spring', stiffness: 420, damping: 24 } as const;
const gentleSpring = { type: 'spring', stiffness: 300, damping: 26 } as const;

// Keep particles outside the target so a link, modal or navigation can replace it immediately.
function signal(target: Element, particles: HTMLElement, strong: boolean) {
  if (document.documentElement.dataset.effects === 'light') return;
  const box = target.getBoundingClientRect();
  if (!box.width || !box.height) return;
  const burst = document.createElement('div');
  burst.className = 'signal-burst';
  burst.style.left = box.left + box.width / 2 + 'px';
  burst.style.top = box.top + box.height / 2 + 'px';
  particles.replaceChildren(burst);

  const ring = document.createElement('i');
  burst.append(ring);
  const size = Math.min(72, box.height);
  ring.style.width = ring.style.height = size + 'px';
  animate(
    ring,
    { scale: [0.5, strong ? 3 : 1.65], opacity: [0.8, 0] },
    {
      duration: strong ? 0.66 : 0.42,
      ease: 'easeOut',
      onComplete: () => burst.remove(),
    },
  );
  const count = strong ? 10 : 6;
  for (let n = 0; n < count; n++) {
    const star = document.createElement('b');
    burst.append(star);
    const angle = (2 * Math.PI * (n + 0.25)) / count;
    const radius = (strong ? 86 : 36) + (n % 2) * 12;
    const dx = Math.cos(angle) * (radius + Math.min(68, box.width / 3));
    const dy = Math.sin(angle) * radius;
    animate(
      star,
      { x: [dx * 0.3, dx], y: [dy * 0.35, dy], opacity: [0, 1, 0], rotate: [0, 95], scale: [0.4, 1, 0.2] },
      { duration: strong ? 0.6 : 0.39, ease: 'easeOut' },
    );
  }
}

function interactions() {
  const particles = document.createElement('div');
  particles.className = 'signal-sky';
  particles.setAttribute('aria-hidden', 'true');
  document.body.append(particles);
  const controller = new AbortController();
  const options = { signal: controller.signal, capture: true };
  const cleanups: Array<() => void> = [];

  // 1. Pointer spotlight beam on luminous cards & glossy buttons
  let lit: HTMLElement | null = null;
  let frame = 0;
  let pointerX = 0;
  let pointerY = 0;
  function paintLight() {
    frame = 0;
    if (!lit) return;
    const rect = lit.getBoundingClientRect();
    lit.style.setProperty('--beam-x', pointerX - rect.left + 'px');
    lit.style.setProperty('--beam-y', pointerY - rect.top + 'px');
  }

  function illuminate(next: HTMLElement | null) {
    if (next === lit) return;
    lit?.classList.remove('lit');
    lit = next;
    lit?.classList.add('lit');
  }
  document.addEventListener(
    'pointermove',
    (event) => {
      if (document.documentElement.dataset.effects === 'light' || event.pointerType === 'touch' || !(event.target instanceof Element)) return;
      illuminate(event.target.closest<HTMLElement>(luminous));
      if (!lit) return;
      pointerX = event.clientX;
      pointerY = event.clientY;
      if (!frame) frame = requestAnimationFrame(paintLight);
    },
    options,
  );
  document.documentElement.addEventListener('pointerleave', () => illuminate(null), options);

  // 2. Motion spring press & hover gestures (inspired by motion.dev/examples)
  cleanups.push(
    press('.sr-btn-glossy, .sr-btn-glossy-ghost, a.sr-spotlight-card', (element) => {
      animate(element, { scale: 0.96 }, snappySpring);
      return () => {
        animate(element, { scale: 1 }, snappySpring);
      };
    }),
  );

  cleanups.push(
    hover('a.sr-spotlight-card', (element) => {
      animate(element, { y: -3 }, gentleSpring);
      return () => {
        animate(element, { y: 0 }, gentleSpring);
      };
    }),
  );

  // 3. Subtle magnetic pull on primary glossy CTA buttons in page content
  for (const btn of document.querySelectorAll<HTMLElement>('main .sr-btn-glossy')) {
    btn.addEventListener(
      'pointermove',
      (event) => {
        if (event.pointerType === 'touch') return;
        const rect = btn.getBoundingClientRect();
        const relX = (event.clientX - rect.left) / rect.width - 0.5;
        const relY = (event.clientY - rect.top) / rect.height - 0.5;
        animate(btn, { x: relX * 7, y: relY * 5 }, { type: 'spring', stiffness: 320, damping: 20 });
      },
      { signal: controller.signal },
    );
    btn.addEventListener(
      'pointerleave',
      () => {
        animate(btn, { x: 0, y: 0 }, { type: 'spring', stiffness: 360, damping: 22 });
      },
      { signal: controller.signal },
    );
  }

  // 4. Playful astronaut badge zero-G hop on hover
  cleanups.push(
    hover('[data-astronaut-badge]', (element) => {
      const icon = element.querySelector('img');
      if (icon) {
        animate(icon, { rotate: [0, -14, 10, -4, 0], y: [0, -4, 0] }, { duration: 0.55, ease: 'easeOut' });
      }
      return () => {};
    }),
  );

  // 5. Icon micro-wiggle on focus/hover for interactive controls
  function highlight(event: Event) {
    if (!(event.target instanceof Element)) return;
    const control = event.target.closest(action);
    if (!control || (event.type === 'focusin' && !control.matches(':focus-visible'))) return;
    if (control.matches('#sr-theme-toggle, [data-astronaut-badge]')) return;
    const icon = control.querySelector('svg:not([hidden]), img');
    if (icon) {
      animate(icon, { rotate: [0, -12, 5, 0], scale: [1, 1.13, 1] }, { duration: 0.38 });
    }
  }
  document.addEventListener('focusin', highlight, options);
  document.addEventListener(
    'pointerover',
    (event) => {
      if (event.pointerType !== 'mouse' || !(event.target instanceof Element)) return;
      const control = event.target.closest(action);
      if (control && !(event.relatedTarget instanceof Node && control.contains(event.relatedTarget))) {
        highlight(event);
      }
    },
    options,
  );

  // 6. Click feedback: cosmic star signal burst + theme toggle spin + mobile drawer stagger
  document.addEventListener(
    'click',
    (event) => {
      if (!(event.target instanceof Element)) return;
      const control = event.target.closest(action);
      if (!control) return;
      const theme = control.matches('#sr-theme-toggle');
      signal(control, particles, theme);
      if (theme) {
        requestAnimationFrame(() => {
          const icons = control.querySelectorAll('svg');
          animate(icons, { rotate: [-120, 0], scale: [0.5, 1] }, { type: 'spring', stiffness: 330, damping: 22 });
        });
      }
      if (control.matches('#sr-mobile-menu-toggle')) {
        requestAnimationFrame(() => {
          const mobileNav = document.getElementById('sr-mobile-nav');
          if (mobileNav && !mobileNav.hidden) {
            const links = mobileNav.querySelectorAll('a');
            animate(links, { opacity: [0, 1], x: [-12, 0] }, { duration: 0.28, delay: stagger(0.045), ease: 'easeOut' });
          }
        });
      }
    },
    options,
  );

  // 7. onChange feedback for checkboxes, radios, selects (e.g. StackOrbit play/pause)
  document.addEventListener(
    'change',
    (event) => {
      if (
        event.target instanceof Element &&
        event.target.matches('select, input[type=checkbox], input[type=radio]')
      ) {
        const host = event.target.closest('label') ?? event.target;
        signal(host, particles, false);
        animate(host, { scale: [0.9, 1.08, 1] }, { duration: 0.34, ease: 'easeOut' });
      }
    },
    options,
  );

  // 8. Details / FAQ accordion toggle animation (paragraphs, command blocks, walkthroughs)
  document.addEventListener(
    'toggle',
    (event) => {
      if (event.target instanceof HTMLDetailsElement && event.target.open) {
        const body = event.target.querySelectorAll(':scope > :not(summary)');
        if (body.length > 0) {
          animate(body, { opacity: [0, 1], y: [-6, 0] }, { duration: 0.28, delay: stagger(0.04), ease: 'easeOut' });
        }
        const plus = event.target.querySelector(':scope > summary > span:last-child');
        if (plus) {
          animate(plus, { scale: [0.85, 1.15, 1] }, { duration: 0.28, ease: 'easeOut' });
        }
      }
    },
    options,
  );

  // 9. CopyCommand state-change confirmation pulse
  document.addEventListener(
    'sr:copied',
    (event) => {
      if (!(event.target instanceof HTMLElement)) return;
      const card = event.target.closest<HTMLElement>('[data-command-card]');
      animate(event.target, { scale: [0.92, 1.08, 1] }, snappySpring);
      if (card) {
        animate(
          card,
          { borderColor: ['var(--sr-border)', 'var(--sr-secondary)', 'var(--sr-border)'] },
          { duration: 0.75, ease: 'easeOut' },
        );
      }
    },
    options,
  );

  return () => {
    controller.abort();
    cancelAnimationFrame(frame);
    illuminate(null);
    for (const cleanup of cleanups) cleanup();
    particles.remove();
  };
}

let stop: (() => void) | undefined;
function configureMotion() {
  stop?.();
  stop = preference.matches ? undefined : interactions();
}
preference.addEventListener('change', configureMotion);
configureMotion();
