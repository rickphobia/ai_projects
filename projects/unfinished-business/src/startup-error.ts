/** The page can't start because index.html lacks something the app needs. */
export class StartupError extends Error {
  override name = "StartupError";
}
