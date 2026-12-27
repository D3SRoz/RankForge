// Talks to the server, using the secret from the link.

let token = location.hash.slice(1);

// Drop the secret from the address bar and history, but let a refresh of this tab keep working.
if (token) {
  sessionStorage.setItem('token', token);
  history.replaceState(null, '', location.pathname);
} else {
  token = sessionStorage.getItem('token') || '';
}

/** Throws an error with a status if the request fails; 0 means the server can't be reached. */
export async function request(method, path, body) {
  let response;
  try {
    response = await fetch(path, {
      method, body: body && JSON.stringify(body), headers: { Authorization: `Bearer ${token}` },
    });
  } catch {
    throw Object.assign(new Error("Can't reach the server. Is it still running?"), { status: 0 });
  }
  const data = await response.json();
  if (!response.ok) throw Object.assign(new Error(data.error), { status: response.status });
  return data;
}
