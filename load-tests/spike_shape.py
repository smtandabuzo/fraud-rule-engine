"""
Fraud Rule Engine — Spike Test
================================
Uses LoadTestShape to control the user ramp, so -u and -r flags are ignored.
Keep this in a separate file — a LoadTestShape subclass in locustfile.py would
override user counts for ALL scenarios, breaking the other four test runs.

Run:
    locust -f load-tests/spike_shape.py --headless --host http://localhost:8080 \
        --html load-tests/results/spike.html --csv load-tests/results/spike

Profile (total ~4 min):
    0:00 →  0:30  ramp 0→100 users  (spawn 10/s) — sudden arrival burst
    0:30 →  1:30  hold 100 users    — peak sustained load
    1:30 →  2:00  drop to 10 users  (spawn 100/s) — traffic subsides
    2:00 →  3:00  hold 10 users     — recovery baseline
    3:00 →  3:30  ramp 0→150 users  (spawn 20/s) — second, larger spike
    3:30 →  4:00  drop to 0         — end
"""

from locust import LoadTestShape
from locustfile import LoadTestUser  # noqa: F401 — registers the user class


class SpikeShape(LoadTestShape):

    stages = [
        {"duration":  30, "users": 100, "spawn_rate": 10},
        {"duration":  90, "users": 100, "spawn_rate": 10},
        {"duration": 120, "users":  10, "spawn_rate": 100},
        {"duration": 180, "users":  10, "spawn_rate": 1},
        {"duration": 210, "users": 150, "spawn_rate": 20},
        {"duration": 240, "users":   0, "spawn_rate": 100},
    ]

    def tick(self):
        t = self.get_run_time()
        for stage in self.stages:
            if t < stage["duration"]:
                return stage["users"], stage["spawn_rate"]
        return None
