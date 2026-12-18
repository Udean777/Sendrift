import { motion, useReducedMotion } from 'motion/react';

const spring = { stiffness: 340, damping: 25 };

export function DraftFolder({ count, open }: { count: number; open: boolean }) {
  const reduced = useReducedMotion();
  const expanded = open || count > 0;

  return (
    <motion.svg
      width="144"
      height="110"
      viewBox="0 0 144 110"
      aria-hidden="true"
      initial={false}
      animate={{ scale: open ? 1.08 : 1 }}
      transition={spring}
    >
      <path
        d="M24 87V38Q24 31 31 31H60L70 41H112Q120 41 120 49V87Z"
        fill="#e59942"
        stroke="#251d49"
        strokeWidth="3"
      />
      {[0, 1, 2].map((index) => {
        const side = index - 1;
        return (
          <motion.g
            key={index}
            initial={false}
            animate={{
              y: expanded ? (open ? -16 : -8) : 9,
              rotate: side * (expanded ? 20 : 4),
              x: side * (expanded ? 21 : 9),
            }}
            transition={{ ...spring, delay: reduced ? 0 : index * 0.035 }}
            style={{ originX: '50%', originY: '100%' }}
          >
            <rect
              x="52"
              y="28"
              width="40"
              height="54"
              rx="6"
              fill={['#bbaaff', '#71efd9', '#faf8ff'][index]}
              stroke="#251d49"
              strokeWidth="2.5"
            />
            <path d="M60 39H84M60 46H76" stroke="#514771" strokeWidth="3" strokeLinecap="round" />
          </motion.g>
        );
      })}
      <motion.path
        initial={false}
        animate={{ scaleY: open ? 0.78 : 1 }}
        transition={spring}
        style={{ originY: '100%' }}
        d="M18 54Q17 50 23 50H121Q127 50 126 55L119 91Q118 96 111 96H33Q26 96 25 91Z"
        fill="#ffda78"
        stroke="#251d49"
        strokeWidth="3"
      />
      <motion.g
        key={count}
        initial={reduced || !count ? false : { scale: 0.35, rotate: -40 }}
        animate={{ scale: 1, rotate: 0 }}
        transition={spring}
      >
        <circle cx="72" cy="76" r="13" fill="#251d49" />
        <motion.path
          initial={false}
          animate={{ d: count ? 'M66 76L70 80L78 72' : 'M66 76L72 70L78 76' }}
          transition={{ duration: reduced ? 0 : 0.2 }}
          fill="none"
          stroke="#76f7db"
          strokeWidth="3"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </motion.g>
    </motion.svg>
  );
}
