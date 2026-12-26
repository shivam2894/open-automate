export interface ExecutionTarget {
  id: 'local' | 'grid' | 'agent';
  name: string;
  description: string;
  accentHex: string;
}

export interface ChapterData {
  id: string;
  indexLabel: string;
  eyebrow: string;
  title: string;
  body: string;
  align: 'left' | 'right';
  targets?: ExecutionTarget[];
  /** Scroll accent color mood */
  accentHex: string;
  secondaryHex: string;
}

export const CHAPTERS: ChapterData[] = [
  {
    id: 'record',
    indexLabel: '01',
    eyebrow: 'RECORD & PLAYBACK',
    title: 'Click, Record, Done',
    body: 'Simply use your website like a real customer. OpenAutomate watches your clicks and typing, then turns them into clean, editable test steps automatically — while never recording passwords.',
    align: 'left',
    accentHex: '#10D67E',
    secondaryHex: '#00D4B5',
  },
  {
    id: 'reuse',
    indexLabel: '02',
    eyebrow: 'REUSABLE BUILDING BLOCKS',
    title: 'Inspect Once, Reuse Everywhere',
    body: 'Point at any button or form field on your screen to capture it once. Reuse it across dozens of tests so you never have to update the same element in multiple places again.',
    align: 'right',
    accentHex: '#00D4B5',
    secondaryHex: '#10D67E',
  },
  {
    id: 'self-heal',
    indexLabel: '03',
    eyebrow: 'SMART RECOVERY',
    title: 'Tests That Fix Themselves',
    body: "When your website's design changes, tests don't just break. OpenAutomate finds the moved button, suggests a safe fix, and waits for your quick approval before updating the test.",
    align: 'left',
    accentHex: '#17E5A8',
    secondaryHex: '#00D4B5',
  },
  {
    id: 'visual-editor',
    indexLabel: '04',
    eyebrow: 'VISUAL TEST EDITOR',
    title: 'Visual Building, Zero Heavy Code',
    body: 'Build complex user journeys by stacking simple visual steps, adding checks, and organizing full test suites. Anyone on your QA team can read and edit a test in seconds.',
    align: 'right',
    accentHex: '#00D4B5',
    secondaryHex: '#14C878',
  },
  {
    id: 'execute',
    indexLabel: '05',
    eyebrow: 'FLEXIBLE EXECUTION',
    title: 'Run Anywhere You Need',
    body: 'Choose the right place for every test run — from fast individual checks to large team suites and private company apps.',
    align: 'left',
    accentHex: '#35C9FF',
    secondaryHex: '#5C9EFF',
    targets: [
      {
        id: 'local',
        name: 'Local Workspace',
        description: 'Run quick checks right inside the platform.',
        accentHex: '#10D67E',
      },
      {
        id: 'grid',
        name: 'Team Grid',
        description: 'Run large batches across shared team machines.',
        accentHex: '#00D4B5',
      },
      {
        id: 'agent',
        name: 'Personal Agent',
        description: 'Run tests securely on your own laptop to reach private company networks and VPNs.',
        accentHex: '#5C9EFF',
      },
    ],
  },
  {
    id: 'results',
    indexLabel: '06',
    eyebrow: 'RESULTS & EVIDENCE',
    title: 'See Exactly What Happened',
    body: 'Every run captures step-by-step timelines, screenshots, and clear logs so testers and developers can spot and fix issues fast without endless back-and-forth.',
    align: 'right',
    accentHex: '#10D67E',
    secondaryHex: '#00D4B5',
  },
];

export const STORY_STOPS = [
  { id: 'hero', label: 'Overview' },
  ...CHAPTERS.map((c) => ({ id: c.id, label: c.title })),
];
