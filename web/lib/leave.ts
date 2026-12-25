/** Loads the next page from the server, so nothing of the previous session stays in memory. */
export const leaveTo = (url: string) => window.location.assign(url);
