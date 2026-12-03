(() => {
    const SAMPLE_MANIFEST = {
        project: "calculator-service",
        version: "1.0",
        tasks: [
            {
                id: "TASK-101",
                title: "Add percentage calculation helper to CalculatorService",
                description: "Implement percentage(double value, double percent) method and unit tests.",
                priority: 1,
                prerequisites: [],
                targetFiles: [
                    "src/main/java/com/demo/calc/CalculatorService.java",
                    "src/test/java/com/demo/calc/CalculatorServiceTest.java"
                ],
                changeType: "ADD_METHOD",
                changes: [
                    {
                        file: "src/main/java/com/demo/calc/CalculatorService.java",
                        operation: "INSERT_BEFORE",
                        anchor: "    // AUTODEV_EXTENSION_POINT",
                        content: "    public double percentage(double value, double percent) {\n        if (percent < 0) {\n            throw new IllegalArgumentException(\"Percent cannot be negative\");\n        }\n        return (value * percent) / 100.0;\n    }\n"
                    },
                    {
                        file: "src/test/java/com/demo/calc/CalculatorServiceTest.java",
                        operation: "INSERT_BEFORE",
                        anchor: "    // AUTODEV_TEST_EXTENSION_POINT",
                        content: "    @Test\n    void percentageCalculatesCorrectly() {\n        assertEquals(25.0, service.percentage(200.0, 12.5), 0.0001);\n    }\n"
                    }
                ]
            }
        ]
    };

    const state = {
        projects: [],
        selectedProjectId: null,
        selectedRunId: null,
        killSwitchActive: false
    };

    const el = (id) => document.getElementById(id);

    function showToast(msg, isError = false) {
        const toast = el("toast");
        toast.textContent = msg;
        toast.style.borderColor = isError ? "#da3633" : "#2ea043";
        toast.classList.remove("hidden");
        setTimeout(() => toast.classList.add("hidden"), 4200);
    }

    function escapeHtml(text) {
        return String(text ?? "")
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;");
    }

    function renderUnifiedDiff(diffText) {
        const container = el("tab-diff");
        if (!diffText) {
            container.innerHTML = `<div class="muted">No diff generated yet.</div>`;
            return;
        }
        container.innerHTML = diffText
            .split("\n")
            .map((line) => {
                let cls = "diff-line";
                if (line.startsWith("+") && !line.startsWith("+++")) cls += " diff-add";
                else if (line.startsWith("-") && !line.startsWith("---")) cls += " diff-del";
                else if (line.startsWith("@@")) cls += " diff-hunk";
                return `<div class="${cls}">${escapeHtml(line)}</div>`;
            })
            .join("");
    }

    function applyRoleVisibility(user) {
        const isOwnerOrAdmin = user && (user.role === "OWNER" || user.role === "ADMIN");
        const isReviewerOrAdmin = user && (user.role === "REVIEWER" || user.role === "ADMIN");
        const isAdmin = user && user.role === "ADMIN";

        document.querySelectorAll(".owner-only").forEach((node) => {
            node.classList.toggle("hidden", !isOwnerOrAdmin);
        });
        el("global-kill-btn").classList.toggle("hidden", !isAdmin);
        el("approve-run-btn").disabled = !isReviewerOrAdmin;
        el("reject-run-btn").disabled = !isReviewerOrAdmin;
    }

    async function initSession() {
        const user = ApiClient.getUser();
        if (!ApiClient.getToken() || !user) {
            el("auth-view").classList.remove("hidden");
            el("dashboard-view").classList.add("hidden");
            el("user-badge").classList.add("hidden");
            return;
        }
        el("auth-view").classList.add("hidden");
        el("dashboard-view").classList.remove("hidden");
        el("user-badge").classList.remove("hidden");
        el("user-name").textContent = user.username;
        el("user-role").textContent = user.role;
        applyRoleVisibility(user);

        await Promise.all([loadKillSwitch(), loadProjects(), loadRunHistory()]);
    }

    async function loadKillSwitch() {
        const ks = await ApiClient.request("/api/kill-switch");
        state.killSwitchActive = ks.globalActive;
        const pill = el("kill-switch-pill");
        const btn = el("global-kill-btn");
        const banner = el("kill-banner");
        pill.classList.toggle("active", ks.globalActive);
        pill.classList.toggle("inactive", !ks.globalActive);
        el("kill-switch-label").textContent = ks.globalActive ? "Kill Switch: ACTIVE" : "Kill Switch: OFF";
        btn.textContent = ks.globalActive ? "Deactivate Global Kill Switch" : "Activate Global Kill Switch";
        if (ks.globalActive) {
            banner.textContent = `EMERGENCY KILL SWITCH ACTIVE — ${ks.reason} (by ${ks.updatedBy})`;
            banner.classList.remove("hidden");
        } else {
            banner.classList.add("hidden");
        }
    }

    async function loadProjects() {
        state.projects = await ApiClient.request("/api/projects");
        const select = el("project-select");
        select.innerHTML = state.projects
            .map((p) => `<option value="${p.id}">${escapeHtml(p.name)} (${escapeHtml(p.repoOwner)}/${escapeHtml(p.repoName)})</option>`)
            .join("");
        if (state.projects.length > 0) {
            if (!state.selectedProjectId || !state.projects.some((p) => p.id === state.selectedProjectId)) {
                state.selectedProjectId = state.projects[0].id;
            }
            select.value = String(state.selectedProjectId);
            renderSelectedProject();
            await loadOrderedTasks();
        }
    }

    function renderSelectedProject() {
        const p = state.projects.find((item) => item.id === state.selectedProjectId);
        if (!p) return;
        el("project-kill-btn").textContent = p.killSwitchActive ? "Resume Project" : "Pause Project";
        el("project-meta").innerHTML = `
            <div class="meta-box"><span class="k">Repository</span><strong>${escapeHtml(p.localRepoPath)}</strong></div>
            <div class="meta-box"><span class="k">Patch Bounds</span><strong>${p.maxFilesPerPatch} files / ${p.maxDiffLines} lines</strong></div>
            <div class="meta-box"><span class="k">Timeout & State</span><strong>${p.commandTimeoutSeconds}s · ${p.killSwitchActive ? "PAUSED" : "ACTIVE"}</strong></div>
        `;
    }

    async function loadOrderedTasks() {
        if (!state.selectedProjectId) return;
        const ordered = await ApiClient.request(`/api/projects/${state.selectedProjectId}/tasks/ordered`);
        const user = ApiClient.getUser();
        const canRun = user && (user.role === "OWNER" || user.role === "ADMIN");

        const list = el("task-list");
        if (ordered.length === 0) {
            list.innerHTML = `<div class="muted">No tasks imported yet. Load sample tasks.json above.</div>`;
            return;
        }
        list.innerHTML = ordered
            .map((t) => `
                <div class="task-item">
                    <div class="task-top">
                        <span><strong>#${t.executionOrder} · ${escapeHtml(t.taskKey)}</strong> · P${t.priority}</span>
                        <span class="badge ${t.status}">${t.status}</span>
                    </div>
                    <div class="task-title">${escapeHtml(t.title)}</div>
                    <div class="muted">Type: ${escapeHtml(t.changeType)} · Prereqs: ${t.prerequisites.length ? escapeHtml(t.prerequisites.join(", ")) : "None"}</div>
                    ${canRun ? `
                        <div class="actions-row">
                            <button class="btn btn-ghost btn-sm" onclick="window.__triggerTask('${escapeHtml(t.taskKey)}', true)">Dry Run</button>
                            <button class="btn btn-primary btn-sm" onclick="window.__triggerTask('${escapeHtml(t.taskKey)}', false)">Run Task</button>
                        </div>
                    ` : ""}
                </div>
            `)
            .join("");
    }

    async function loadRunHistory() {
        const runs = await ApiClient.request("/api/runs");
        const tbody = el("run-history-body");
        tbody.innerHTML = runs
            .map((r) => `
                <tr>
                    <td>#${r.id}</td>
                    <td><strong>${escapeHtml(r.taskKey)}</strong></td>
                    <td>${r.dryRun ? "DRY RUN" : "LIVE"}</td>
                    <td><span class="badge ${r.status}">${r.status}</span></td>
                    <td>${r.patch ? `${r.patch.fileCount}f (+${r.patch.linesAdded}/-${r.patch.linesRemoved})` : "-"}</td>
                    <td>${r.testExitCode === null || r.testExitCode === undefined ? "-" : `exit ${r.testExitCode}`}</td>
                    <td>${r.prUrl ? `<a href="${escapeHtml(r.prUrl)}" target="_blank" style="color:#79c0ff">PR #${r.prNumber} (Draft)</a>` : "-"}</td>
                    <td>${escapeHtml(r.triggeredBy)}</td>
                    <td><button class="btn btn-ghost btn-sm" onclick="window.__inspectRun(${r.id})">Inspect</button></td>
                </tr>
            `)
            .join("");
    }

    window.__triggerTask = async (taskKey, dryRun) => {
        try {
            const run = await ApiClient.request(`/api/projects/${state.selectedProjectId}/runs`, {
                method: "POST",
                body: JSON.stringify({ taskKey, dryRun, force: false, allowOutOfOrder: false })
            });
            showToast(`${dryRun ? "Dry run" : "Run"} #${run.id} queued for ${taskKey}`);
            await inspectRun(run.id, true);
            await Promise.all([loadOrderedTasks(), loadRunHistory()]);
        } catch (err) {
            showToast(err.message, true);
        }
    };

    window.__inspectRun = async (runId) => {
        await inspectRun(runId, true);
    };

    async function inspectRun(runId, subscribeSse) {
        state.selectedRunId = runId;
        const run = await ApiClient.request(`/api/runs/${runId}`);
        renderRunDetail(run);

        const terminalStatuses = ["PR_CREATED", "DRY_RUN_COMPLETE", "REJECTED", "FAILED", "KILLED"];
        if (subscribeSse && !terminalStatuses.includes(run.status)) {
            SseClient.subscribeToRun(runId, {
                onEvent: async (type, evt) => {
                    if (type === "LOG" && evt.payload?.line) {
                        el("tab-logs").textContent += evt.payload.line + "\n";
                    } else if (type === "TEST_OUTPUT" && evt.payload?.line) {
                        el("tab-tests").textContent += evt.payload.line + "\n";
                    } else if (type === "PATCH_READY" && evt.payload?.unifiedDiff) {
                        renderUnifiedDiff(evt.payload.unifiedDiff);
                    }
                    if (["STATUS_CHANGE", "APPROVAL_REQUIRED", "PR_CREATED", "DRY_RUN_COMPLETE", "REJECTED", "FAILED", "KILLED"].includes(type)) {
                        const updated = await ApiClient.request(`/api/runs/${runId}`);
                        renderRunDetail(updated);
                        await Promise.all([loadOrderedTasks(), loadRunHistory()]);
                    }
                }
            });
        }
    }

    function renderRunDetail(run) {
        const user = ApiClient.getUser();
        const canKill = user && (user.role === "OWNER" || user.role === "ADMIN") &&
            ["QUEUED", "VALIDATING", "PLANNING", "PATCH_GENERATED", "TESTING"].includes(run.status);

        el("run-header-actions").innerHTML = canKill
            ? `<button id="kill-single-run-btn" class="btn btn-danger btn-sm" type="button">Kill Run #${run.id}</button>`
            : "";
        if (canKill) {
            el("kill-single-run-btn").onclick = async () => {
                await ApiClient.request(`/api/runs/${run.id}/kill`, {
                    method: "POST",
                    body: JSON.stringify({ reason: "Stopped from Run Inspector" })
                });
                showToast(`Killed run #${run.id}`);
                await inspectRun(run.id, false);
                await loadRunHistory();
            };
        }

        el("run-summary").innerHTML = `
            <strong>Run #${run.id}</strong> · Task <strong>${escapeHtml(run.taskKey)}</strong> ·
            Mode: <strong>${run.dryRun ? "DRY RUN" : "LIVE"}</strong> ·
            Status: <span class="badge ${run.status}">${run.status}</span> ·
            Command: <code>${escapeHtml(run.mavenCommand)}</code>
            ${run.prUrl ? `<br>Draft PR: <a href="${escapeHtml(run.prUrl)}" target="_blank" style="color:#79c0ff">${escapeHtml(run.prUrl)}</a> (branch: <code>${escapeHtml(run.prBranch)}</code>)` : ""}
            ${run.errorMessage ? `<br><span class="error-text">${escapeHtml(run.errorMessage)}</span>` : ""}
        `;

        const canReview = user && (user.role === "REVIEWER" || user.role === "ADMIN");
        el("approval-panel").classList.toggle("hidden", !(run.status === "AWAITING_APPROVAL" && canReview));

        el("tab-logs").textContent = run.logsText || "";
        el("tab-tests").textContent = run.testOutputLog || "No Maven test output yet.";
        renderUnifiedDiff(run.patch?.unifiedDiff || "");
    }

    function wireEvents() {
        el("login-form").onsubmit = async (e) => {
            e.preventDefault();
            el("auth-error").classList.add("hidden");
            try {
                const res = await ApiClient.request("/api/auth/login", {
                    method: "POST",
                    body: JSON.stringify({
                        username: el("login-username").value,
                        password: el("login-password").value
                    })
                });
                ApiClient.setSession(res);
                await initSession();
            } catch (err) {
                el("auth-error").textContent = err.message;
                el("auth-error").classList.remove("hidden");
            }
        };

        document.querySelectorAll("[data-demo-user]").forEach((btn) => {
            btn.onclick = () => {
                el("login-username").value = btn.dataset.demoUser;
                el("login-password").value = btn.dataset.demoPass;
                el("login-form").requestSubmit();
            };
        });

        el("logout-btn").onclick = () => {
            SseClient.close();
            ApiClient.clearSession();
            initSession();
        };

        el("project-select").onchange = async (e) => {
            state.selectedProjectId = Number(e.target.value);
            renderSelectedProject();
            await loadOrderedTasks();
        };

        el("toggle-new-project-btn").onclick = () => el("new-project-form").classList.toggle("hidden");

        el("new-project-form").onsubmit = async (e) => {
            e.preventDefault();
            try {
                const created = await ApiClient.request("/api/projects", {
                    method: "POST",
                    body: JSON.stringify({
                        name: el("proj-name").value,
                        localRepoPath: el("proj-local-path").value,
                        repoOwner: el("proj-owner").value,
                        repoName: el("proj-repo").value,
                        maxFilesPerPatch: Number(el("proj-max-files").value),
                        maxDiffLines: Number(el("proj-max-lines").value),
                        commandTimeoutSeconds: Number(el("proj-timeout").value)
                    })
                });
                state.selectedProjectId = created.id;
                el("new-project-form").classList.add("hidden");
                showToast(`Created project ${created.name}`);
                await loadProjects();
            } catch (err) {
                showToast(err.message, true);
            }
        };

        el("load-sample-tasks-btn").onclick = () => {
            el("tasks-json-input").value = JSON.stringify(SAMPLE_MANIFEST, null, 2);
        };

        el("validate-tasks-btn").onclick = async () => {
            const box = el("validation-result");
            try {
                const res = await ApiClient.request(`/api/projects/${state.selectedProjectId}/tasks/validate`, {
                    method: "POST",
                    body: el("tasks-json-input").value
                });
                box.classList.remove("hidden", "valid", "invalid");
                if (res.valid) {
                    box.classList.add("valid");
                    box.innerHTML = `Valid! Ordered execution: ${res.orderedPlan.map((s) => `${s.executionOrder}. ${escapeHtml(s.taskKey)} (P${s.priority})`).join(" → ")}`;
                } else {
                    box.classList.add("invalid");
                    box.innerHTML = res.errors.map(escapeHtml).join("<br>");
                }
            } catch (err) {
                showToast(err.message, true);
            }
        };

        el("import-tasks-btn").onclick = async () => {
            try {
                await ApiClient.request(`/api/projects/${state.selectedProjectId}/tasks/import`, {
                    method: "POST",
                    body: el("tasks-json-input").value
                });
                showToast("Tasks validated and imported");
                await loadOrderedTasks();
            } catch (err) {
                showToast(err.details?.join("; ") || err.message, true);
            }
        };

        el("run-next-btn").onclick = async () => {
            try {
                const run = await ApiClient.request(`/api/projects/${state.selectedProjectId}/runs`, {
                    method: "POST",
                    body: JSON.stringify({ dryRun: false, force: false, allowOutOfOrder: false })
                });
                showToast(`Run #${run.id} started for ${run.taskKey}`);
                await inspectRun(run.id, true);
                await Promise.all([loadOrderedTasks(), loadRunHistory()]);
            } catch (err) {
                showToast(err.message, true);
            }
        };

        el("approve-run-btn").onclick = async () => {
            if (!state.selectedRunId) return;
            try {
                const updated = await ApiClient.request(`/api/runs/${state.selectedRunId}/approve`, {
                    method: "POST",
                    body: JSON.stringify({ comment: el("approval-comment").value })
                });
                showToast(`Approved! Draft PR #${updated.prNumber} created.`);
                renderRunDetail(updated);
                await Promise.all([loadOrderedTasks(), loadRunHistory()]);
            } catch (err) {
                showToast(err.message, true);
            }
        };

        el("reject-run-btn").onclick = async () => {
            if (!state.selectedRunId) return;
            try {
                const updated = await ApiClient.request(`/api/runs/${state.selectedRunId}/reject`, {
                    method: "POST",
                    body: JSON.stringify({ comment: el("approval-comment").value || "Requested revisions" })
                });
                showToast(`Run #${updated.id} rejected.`);
                renderRunDetail(updated);
                await Promise.all([loadOrderedTasks(), loadRunHistory()]);
            } catch (err) {
                showToast(err.message, true);
            }
        };

        el("global-kill-btn").onclick = async () => {
            try {
                const path = state.killSwitchActive
                    ? "/api/admin/kill-switch/deactivate"
                    : "/api/admin/kill-switch/activate";
                await ApiClient.request(path, {
                    method: "POST",
                    body: JSON.stringify({ reason: state.killSwitchActive ? "Cleared from dashboard" : "Emergency stop triggered from dashboard" })
                });
                await Promise.all([loadKillSwitch(), loadRunHistory()]);
                showToast("Global kill switch updated");
            } catch (err) {
                showToast(err.message, true);
            }
        };

        el("project-kill-btn").onclick = async () => {
            const proj = state.projects.find((p) => p.id === state.selectedProjectId);
            if (!proj) return;
            try {
                await ApiClient.request(`/api/projects/${proj.id}/kill-switch?active=${!proj.killSwitchActive}`, {
                    method: "POST",
                    body: JSON.stringify({ reason: "Project kill switch toggled" })
                });
                await Promise.all([loadProjects(), loadRunHistory()]);
                showToast("Project kill switch updated");
            } catch (err) {
                showToast(err.message, true);
            }
        };

        el("refresh-runs-btn").onclick = loadRunHistory;

        document.querySelectorAll(".tab").forEach((tab) => {
            tab.onclick = () => {
                document.querySelectorAll(".tab").forEach((t) => t.classList.remove("active"));
                tab.classList.add("active");
                const name = tab.dataset.tab;
                el("tab-logs").classList.toggle("hidden", name !== "logs");
                el("tab-tests").classList.toggle("hidden", name !== "tests");
                el("tab-diff").classList.toggle("hidden", name !== "diff");
            };
        });
    }

    wireEvents();
    initSession();
})();
