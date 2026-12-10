const shapes = {
  activity: "M2 12h5l3-8 4 16 3-8h5",
  arrow: "M4 12h15m-6-6 6 6-6 6",
  bell: "M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4",
  camera: "M3 7h11a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H3a1 1 0 0 1-1-1V8a1 1 0 0 1 1-1ZM16 10l5-3v10l-5-3",
  check: "m5 12 4 4L19 6",
  chevron: "m6 9 6 6 6-6",
  clock: "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20ZM12 6v6l4 2",
  close: "m6 6 12 12M18 6 6 18",
  eye: "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12Zm13 0a3 3 0 1 0-6 0 3 3 0 0 0 6 0Z",
  eyeOff: "m3 3 18 18M10 5.2a10 10 0 0 1 2-.2c6 0 10 7 10 7a17 17 0 0 1-2.4 3.1M6.3 6.6C3.6 8.6 2 12 2 12s4 7 10 7c1.6 0 3-.4 4.3-1.1M9 10a3 3 0 0 0 4.2 4.2",
  heart: "M20.8 4.9a5.4 5.4 0 0 0-7.6 0L12 6.1l-1.2-1.2a5.4 5.4 0 0 0-7.6 7.6L12 21l8.8-8.5a5.4 5.4 0 0 0 0-7.6Z M2 12h5l2-3 3 6 2-3h8",
  help: "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20Zm0-6a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM5 5l4 4m6 6 4 4m0-14-4 4m-6 6-4 4",
  home: "m3 10 9-7 9 7v10H3ZM9 20v-7h6v7",
  info: "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20Zm0-15v5m0 4h.01",
  lock: "M6 11h12a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2Zm2 0V7a4 4 0 0 1 8 0v4m-4 4v2",
  logout: "M10 17l5-5-5-5m5 5H2m9-9h9a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-9",
  mail: "M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2Zm-2 3 10 6 10-6",
  menu: "M4 6h16M4 12h16M4 18h16",
  plus: "M12 5v14M5 12h14",
  search: "M10.5 18a7.5 7.5 0 1 0 0-15 7.5 7.5 0 0 0 0 15ZM16 16l5 5",
  settings: "M9 3h6l.6 3 2 .9 2.6-.9 2 3.5-2.1 2.1v1.8l2.1 2.1-2 3.5-2.6-.9-2 .9-.6 3H9l-.6-3-2-.9-2.6.9-2-3.5 2.1-2.1v-1.8L1.8 9.5l2-3.5 2.6.9 2-.9ZM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6Z",
  shield: "M12 22s7-3.5 7-10V6l-7-3-7 3v6c0 6.5 7 10 7 10Zm-3-10 2 2 4-4",
  user: "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm-7 8v-1a5 5 0 0 1 5-5h4a5 5 0 0 1 5 5v1",
  users: "M9 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm7 8v-1a5 5 0 0 0-5-5H7a5 5 0 0 0-5 5v1m15-15a4 4 0 0 1 0 7m5 8v-1a5 5 0 0 0-3-4.6",
};

export type IconName = keyof typeof shapes;

export function Icon({ name, size = 18 }: { name: IconName; size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
      <path d={shapes[name]} />
    </svg>
  );
}
