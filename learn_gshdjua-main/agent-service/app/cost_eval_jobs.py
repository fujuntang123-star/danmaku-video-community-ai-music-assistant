import os
import subprocess
import sys
from pathlib import Path
from threading import Lock

PROJECT_DIR = Path(__file__).resolve().parents[1]

_job_lock = Lock()
_job: subprocess.Popen | None = None
_model_id: str | None = None
_mode: str | None = None

def start_cost_run(
    model_id: str,
    prompt_version: int | None = None,
    *,
    expected_output_tokens: int | None = None,
) -> bool:
    global _job, _model_id, _mode

    with _job_lock:
        if _job is not None and _job.poll() is None:
            return False

        command = [
            sys.executable, "-X", "utf8", "-u",
            "-m", "evaluation.run_cost_eval", f"--model-id={model_id}",
        ]
        if prompt_version is not None:
            command.extend(["--prompt-version", str(prompt_version)])
        if expected_output_tokens is not None:
            command.extend(["--simulate", "--expected-output-tokens", str(expected_output_tokens)])
        _job = subprocess.Popen(
            command,
            cwd=PROJECT_DIR,
            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
        )
        _model_id = model_id
        _mode = "simulation" if expected_output_tokens is not None else "real"
        return True


def get_cost_run_status() -> dict:
    with _job_lock:
        if _job is None:
            return {"running": False, "exitCode": None, "modelId": None}

        exit_code = _job.poll()
        return {
            "running": exit_code is None,
            "exitCode": exit_code,
            "modelId": _model_id,
            "mode": _mode,
        }