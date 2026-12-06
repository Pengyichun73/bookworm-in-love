export async function runOptimistic<Result>(apply: () => void, commit: () => Promise<Result>, rollback: () => void): Promise<Result> {
  apply();
  try { return await commit(); }
  catch (failure) { rollback(); throw failure; }
}
