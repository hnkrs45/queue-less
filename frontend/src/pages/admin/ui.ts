export const card = 'bg-white border border-slate-200 rounded-xl p-6 shadow-xs space-y-4'
export const input = 'w-full border border-slate-300 rounded-lg px-3 py-2 text-sm bg-white'
export const label = 'block text-xs font-medium text-slate-700 mb-1'
export const primary =
  'bg-blue-700 hover:bg-blue-800 disabled:opacity-50 text-white px-4 py-2 rounded-lg text-sm font-semibold cursor-pointer'
export const secondary =
  'border border-slate-300 text-slate-800 bg-white hover:bg-slate-50 disabled:opacity-50 px-3 py-1.5 rounded-lg text-sm font-medium cursor-pointer'

/** Runs a change, reports the outcome, then reloads the console. Resolves to whether it worked. */
export type Run = (action: () => Promise<unknown>, done: string) => Promise<boolean>
