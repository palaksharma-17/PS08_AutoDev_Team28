-- AutoDev (PS08) Initial Demo Seed Data

INSERT INTO kill_switches (scope, active, reason, updated_by)
VALUES ('GLOBAL', FALSE, 'System operational', 'system');

INSERT INTO projects (
    name,
    repo_owner,
    repo_name,
    repo_url,
    local_repo_path,
    default_branch,
    max_files_per_patch,
    max_diff_lines,
    command_timeout_seconds,
    kill_switch_active,
    owner_username
)
VALUES (
    'Demo Calculator Service',
    'autodev-demo',
    'calculator-service',
    'https://github.com/autodev-demo/calculator-service',
    'builtin:demo-repo',
    'main',
    5,
    250,
    60,
    FALSE,
    'owner'
);
