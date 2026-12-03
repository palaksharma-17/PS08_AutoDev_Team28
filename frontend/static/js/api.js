const ApiClient = (() => {
    const TOKEN_KEY = "autodev_jwt";
    const USER_KEY = "autodev_user";

    function getToken() {
        return localStorage.getItem(TOKEN_KEY);
    }

    function getUser() {
        const raw = localStorage.getItem(USER_KEY);
        return raw ? JSON.parse(raw) : null;
    }

    function setSession(authResponse) {
        localStorage.setItem(TOKEN_KEY, authResponse.token);
        localStorage.setItem(USER_KEY, JSON.stringify(authResponse.user));
    }

    function clearSession() {
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(USER_KEY);
    }

    async function request(path, options = {}) {
        const headers = { ...(options.headers || {}) };
        const token = getToken();
        if (token) {
            headers["Authorization"] = `Bearer ${token}`;
        }
        if (options.body && !headers["Content-Type"]) {
            headers["Content-Type"] = "application/json";
        }

        const response = await fetch(path, { ...options, headers });
        const contentType = response.headers.get("content-type") || "";
        const data = contentType.includes("application/json")
            ? await response.json()
            : await response.text();

        if (!response.ok) {
            const err = new Error(data?.error || data?.message || `HTTP ${response.status}`);
            err.status = response.status;
            err.details = data?.details || [];
            err.payload = data;
            throw err;
        }
        return data;
    }

    return { getToken, getUser, setSession, clearSession, request };
})();
