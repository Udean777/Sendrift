import { scroll } from 'motion';

function landingScroll() {
  // Rotate the scenery independently of the live parcel path and the pilot's pointer tracking.
  const hero = document.querySelector<HTMLElement>('.launch');
  const scene = hero?.querySelector<HTMLElement>('.scene');
  const sky = hero?.querySelector<SVGGElement>('[data-sky]');
  const stopSky =
    hero &&
    sky &&
    scroll(
      (progress) => {
        // Keep the pilot, phone and parcel animation in the same coordinate space.
        if (scene) scene.style.translate = `0 ${progress * 12}%`;
        sky.setAttribute(
          'transform',
          `translate(270 230) rotate(${progress * 38}) scale(${1 - progress * 0.16}) translate(-270 -230)`,
        );
      },
      { target: hero, offset: ['start start', 'end start'] },
    );

  const stack = document.querySelector<HTMLElement>('.stack');
  const orbit = stack?.querySelector<HTMLElement>('.orbit');
  const rings = stack?.querySelectorAll<HTMLElement>('.ring');
  const stopOrbit =
    stack &&
    orbit &&
    scroll(
      (progress) => {
        // The outer and inner rings settle at different depths around the astronaut.
        const distance = 2 * progress - 1;
        orbit.style.translate = `0 ${distance * 7}%`;
        rings?.forEach((ring, index) => {
          ring.style.scale = String(1 - distance ** 2 * (index === 0 ? 0.32 : 0.14));
        });
      },
      { target: stack, offset: ['start end', 'end start'] },
    );

  const stops = Array.from(document.querySelectorAll<HTMLElement>('.flight-plan > div'));
  const plan = document.querySelector<HTMLElement>('.flight-plan');
  const stopPlan =
    plan &&
    scroll(
      (progress) => {
        stops.forEach((item, index) => {
          const distance = progress * (stops.length - 1) - index;
          item.style.setProperty('--distance', String(Math.min(1, Math.max(0, distance))));
          item.classList.toggle('reached', distance >= -0.02);
        });
      },
      { target: plan, offset: ['start 92%', 'end 65%'] },
    );

  return () => {
    stopPlan?.();
    stopSky?.();
    scene?.style.removeProperty('translate');
    stopOrbit?.();
    orbit?.style.removeProperty('translate');
    rings?.forEach((ring) => ring.style.removeProperty('scale'));
    stops.forEach((item) => {
      item.style.removeProperty('--distance');
      item.classList.remove('reached');
    });
    sky?.removeAttribute('transform');
  };
}

const preference = matchMedia('(prefers-reduced-motion: reduce)');
let stop: (() => void) | undefined;
function configureScroll() {
  stop?.();
  stop = preference.matches ? undefined : landingScroll();
}
preference.addEventListener('change', configureScroll);
configureScroll();
