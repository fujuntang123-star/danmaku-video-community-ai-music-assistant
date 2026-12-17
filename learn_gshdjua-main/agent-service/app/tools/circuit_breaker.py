import threading
import time


class CircuitBreaker:
    """按工具名称记录故障，并在连续失败后暂时阻止调用。"""

    def __init__(
        self,
        failure_threshold: int = 3,
        recovery_seconds: float = 30.0,
    ) -> None:
        if failure_threshold < 1:
            raise ValueError("failure_threshold 必须至少为 1")
        if recovery_seconds < 0:
            raise ValueError("recovery_seconds 不能小于 0")

        self._failure_threshold = failure_threshold
        self._recovery_seconds = recovery_seconds
        self._circuits = {}
        self._lock = threading.Lock()

    def allow(self, tool: str) -> bool:
        """故障冷却期间拒绝调用，冷却后只放行一个探测请求。"""

        with self._lock:
            circuit = self._circuits.setdefault(
                tool,
                {
                    "failures": 0,
                    "opened_at": 0.0,
                    "probe_in_flight": False,
                },
            )

            # 断路器关闭时，正常允许工具调用。
            if circuit["opened_at"] == 0.0:
                return True

            # 冷却时间尚未结束时，不再请求故障中的服务。
            if time.monotonic() - circuit["opened_at"] < self._recovery_seconds:
                return False

            # 冷却结束后只允许一个请求探测服务是否恢复。
            if circuit["probe_in_flight"]:
                return False

            circuit["probe_in_flight"] = True
            return True

    def record_success(self, tool: str) -> None:
        """探测成功后清除该工具的故障状态。"""

        with self._lock:
            self._circuits.pop(tool, None)

    def record_failure(self, tool: str) -> None:
        """记录失败；探测请求失败时重新开始冷却计时。"""

        with self._lock:
            circuit = self._circuits.setdefault(
                tool,
                {
                    "failures": 0,
                    "opened_at": 0.0,
                    "probe_in_flight": False,
                },
            )

            was_probe = circuit["probe_in_flight"]
            circuit["probe_in_flight"] = False
            circuit["failures"] += 1

            if was_probe or circuit["failures"] >= self._failure_threshold:
                circuit["opened_at"] = time.monotonic()

    def release_probe(self, tool: str) -> None:
        """探测遇到不可重试错误时释放探测名额。"""

        with self._lock:
            circuit = self._circuits.get(tool)
            if circuit is not None:
                circuit["probe_in_flight"] = False


# Agent 进程内共享断路器，各工具通过名称维护独立状态。
tool_circuit_breaker = CircuitBreaker(
    failure_threshold=3,
    recovery_seconds=30.0,
)