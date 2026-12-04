"""验证上课提醒的排程计算（纯 Kotlin 逻辑的等价 Python 复刻）。

检查点：
1. 单周课只在奇数周排闹钟
2. 双周课只在偶数周排
3. 已过时间的课不排
4. 课前提前分钟数正确
5. 连堂课的起止时间取首节开始 / 末节结束
"""
from datetime import date, datetime, time, timedelta

# 默认作息（与项目 defaultPeriodTimes 对齐的常见配置）
PERIODS = [
    (1, time(8, 0), time(8, 45)),
    (2, time(8, 55), time(9, 40)),
    (3, time(10, 0), time(10, 45)),
    (4, time(10, 55), time(11, 40)),
    (5, time(14, 0), time(14, 45)),
    (6, time(14, 55), time(15, 40)),
    (7, time(16, 0), time(16, 45)),
    (8, time(16, 55), time(17, 40)),
]

TERM_START = date(2026, 9, 7)  # 周一
TERM_WEEKS = 20


def week_of(day: date) -> int:
    return (day - TERM_START).days // 7 + 1


def build_alarms(courses, today, now, advance=10, before=True, on_start=True, on_end=False,
                 horizon=7):
    """复刻 ClassReminders.reschedule 的核心逻辑。"""
    alarms = []
    for offset in range(horizon + 1):
        day = today + timedelta(days=offset)
        week = week_of(day)
        if week < 1 or week > TERM_WEEKS:
            continue
        for c in courses:
            if c["day"] != day.isoweekday() or week not in c["weeks"]:
                continue
            start_pt = next(p for p in PERIODS if p[0] == c["start"])
            end_pt = next(p for p in PERIODS if p[0] == c["end"])
            start_at = datetime.combine(day, start_pt[1])
            end_at = datetime.combine(day, end_pt[2])

            if before and advance > 0:
                at = start_at - timedelta(minutes=advance)
                if at > now:
                    alarms.append(("课前", c["name"], at))
            if on_start and start_at > now:
                alarms.append(("上课", c["name"], start_at))
            if on_end and end_at > now:
                alarms.append(("下课", c["name"], end_at))
    return alarms


# ---- 用例 1：单周课（第 1,3,5... 周）----
odd_course = {"name": "单周课", "day": 3, "start": 3, "end": 4,
              "weeks": list(range(1, 17, 2))}
# 2026-09-07 是第 1 周周一，第 3 周周三是 9/23
today = date(2026, 9, 7)
now = datetime(2026, 9, 7, 7, 0)
alarms = build_alarms([odd_course], today, now, horizon=20)
dates = {a[2].date() for a in alarms}
assert date(2026, 9, 9) in dates, "第1周周三应有课"
assert date(2026, 9, 16) not in dates, "第2周（双周）不应有课"
assert date(2026, 9, 23) in dates, "第3周周三应有课"
print("用例1 单周课 OK:", sorted(dates)[:4])

# ---- 用例 2：双周课 ----
even_course = {"name": "双周课", "day": 3, "start": 3, "end": 4,
               "weeks": list(range(2, 17, 2))}
alarms = build_alarms([even_course], today, now, horizon=20)
dates = {a[2].date() for a in alarms}
assert date(2026, 9, 9) not in dates, "第1周不应有双周课"
assert date(2026, 9, 16) in dates, "第2周周三应有课"
print("用例2 双周课 OK:", sorted(dates))

# ---- 用例 3：已过时间不排 ----
morning = {"name": "早课", "day": 1, "start": 1, "end": 2, "weeks": list(range(1, 21))}
now_late = datetime(2026, 9, 7, 12, 0)  # 周一中午，早课已结束
alarms = build_alarms([morning], today, now_late, horizon=0)
assert not any(a[2].date() == date(2026, 9, 7) for a in alarms), "当天已过的课不应排"
print("用例3 已过时间跳过 OK")

# ---- 用例 4：提前分钟数 ----
now_early = datetime(2026, 9, 7, 7, 0)
alarms = build_alarms([morning], today, now_early, advance=15, horizon=0)
before_alarm = [a for a in alarms if a[0] == "课前"]
assert before_alarm, "应有课前提醒"
assert before_alarm[0][2] == datetime(2026, 9, 7, 7, 45), before_alarm[0][2]
print("用例4 提前15分钟 OK:", before_alarm[0][2])

# ---- 用例 5：连堂取首节开始 / 末节结束 ----
long_course = {"name": "连堂课", "day": 1, "start": 1, "end": 4,
               "weeks": list(range(1, 21))}
alarms = build_alarms([long_course], today, now_early, on_end=True, horizon=0)
start_alarm = [a for a in alarms if a[0] == "上课"][0]
end_alarm = [a for a in alarms if a[0] == "下课"][0]
assert start_alarm[2] == datetime(2026, 9, 7, 8, 0), start_alarm
assert end_alarm[2] == datetime(2026, 9, 7, 11, 40), end_alarm
print("用例5 连堂 8:00–11:40 OK")

# ---- 用例 6：假期（学期开始前）不排 ----
before_term = date(2026, 8, 1)
alarms = build_alarms([morning], before_term, datetime(2026, 8, 1, 7, 0), horizon=7)
assert not alarms, "开学前不应有任何提醒"
print("用例6 假期不排 OK")

print("\nALL REMINDER CHECKS PASSED")
