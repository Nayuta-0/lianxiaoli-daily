function withTimeout(promise, ms) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('login check timeout')), ms);
    promise.then(
      (value) => { clearTimeout(timer); resolve(value); },
      (error) => { clearTimeout(timer); reject(error); },
    );
  });
}

export async function checkSession({ client, expectedSelfId = null, timeoutMs = 10000 }) {
  if (!client?.ready) {
    return { ready: false, selfId: null, nickname: null, reason: 'not_connected', error: null };
  }
  try {
    const response = await withTimeout(client.call('get_login_info', {}, timeoutMs), timeoutMs);
    const data = response?.data && typeof response.data === 'object' ? response.data : response;
    const selfId = data?.user_id != null ? String(data.user_id) : '';
    const nickname = data?.nickname != null ? String(data.nickname) : '';
    if (!selfId) {
      return { ready: false, selfId: null, nickname, reason: 'not_logged_in', error: 'QQ login info is empty' };
    }
    if (expectedSelfId != null && String(expectedSelfId) !== selfId) {
      return { ready: false, selfId, nickname, reason: 'wrong_account', error: 'QQ account does not match configuration' };
    }
    return { ready: true, selfId, nickname, reason: null, error: null };
  } catch (error) {
    return {
      ready: false, selfId: null, nickname: null, reason: 'not_logged_in',
      error: error?.message || String(error),
    };
  }
}
