"""验证 XuexitongLauncher 的 URL 解析逻辑（纯逻辑复刻）。"""
import re


def extract_work_id(text: str) -> str:
    if not text:
        return ""
    for pat, flags in (
        (r"[?&](?:workId|workid)=(\d+)", re.I),
        (r"work-(\d+)", re.I),
        (r"/work/(\d+)", re.I),
    ):
        m = re.search(pat, text, flags)
        if m:
            return m.group(1)
    return ""


def extract_param(text: str, name: str) -> str:
    if not text:
        return ""
    m = re.search(r"[?&]%s=([^&#]+)" % re.escape(name), text, re.I)
    if not m:
        return ""
    v = m.group(1)
    return "" if v in ("", "null") else v


def normalize_work_url(raw: str):
    url = raw.strip()
    if not url or not url.startswith("http"):
        return None
    low = url.lower()
    on_mooc = "mooc1.chaoxing.com" in low or "mooc1-1.chaoxing.com" in low
    looks_work = "/work" in low or "/api/work" in low or "workid" in low
    return url if (on_mooc and looks_work) else None


def resolve_work_target(attachment_url, course_id, clazz_id, work_id, job_id=""):
    direct = normalize_work_url(attachment_url)
    if direct:
        return direct
    wid = work_id or extract_work_id(attachment_url)
    if not wid:
        return None
    job = job_id or ("work-%s" % wid)
    parts = ["api=1", "workId=%s" % wid, "jobid=%s" % job, "originJobId=%s" % job,
             "needRedirect=true", "skipHeader=true"]
    if course_id:
        parts.append("courseid=%s" % course_id)
    if clazz_id:
        parts.append("clazzId=%s" % clazz_id)
    parts += ["ut=s", "mooc2=1"]
    return "https://mooc1.chaoxing.com/mooc-ans/api/work?" + "&".join(parts)


# ---- 1. workId 提取 ----
assert extract_work_id("https://mooc1.chaoxing.com/mooc-ans/work?workId=123456") == "123456"
assert extract_work_id("https://x.com/a?workid=9988&b=1") == "9988"
assert extract_work_id("jobid=work-777abc") == "777"
assert extract_work_id("https://mooc1.chaoxing.com/work/555") == "555"
assert extract_work_id("https://notice.chaoxing.com/pc/notice/myNotice") == ""
assert extract_work_id("") == ""
print("1. workId 提取 OK")

# ---- 2. 参数提取 ----
assert extract_param("https://x.com/a?courseId=2033&clazzid=44", "courseId") == "2033"
assert extract_param("https://x.com/a?courseid=2033&clazzid=44", "clazzid") == "44"
assert extract_param("https://x.com/a?courseId=null", "courseId") == ""
assert extract_param("", "courseId") == ""
print("2. 参数提取 OK")

# ---- 3. 直链判定 ----
assert normalize_work_url("https://mooc1.chaoxing.com/mooc-ans/api/work?workId=1") is not None
assert normalize_work_url("https://mooc1-1.chaoxing.com/mooc-ans/work/123") is not None
assert normalize_work_url("https://notice.chaoxing.com/pc/notice/myNotice") is None
assert normalize_work_url("") is None
assert normalize_work_url("ftp://mooc1.chaoxing.com/work/1") is None
print("3. 直链判定 OK")

# ---- 4. 拼作答页 URL ----
url = resolve_work_target("", "2033", "44", "123456")
assert url is not None
assert "workId=123456" in url
assert "jobid=work-123456" in url
assert "originJobId=work-123456" in url
assert "courseid=2033" in url
assert "clazzId=44" in url
assert "needRedirect=true" in url
assert "skipHeader=true" in url
assert "mooc2=1" in url
print("4. 作答页 URL OK")
print("   ", url)

# ---- 5. 从附件 URL 反推 workId ----
url2 = resolve_work_target(
    "https://mooc1.chaoxing.com/mooc-ans/work?workId=654321&courseId=99", "", "", "")
assert url2 is not None and "workId=654321" in url2
print("5. 从附件反推 OK")

# ---- 6. 直链优先 ----
direct = "https://mooc1.chaoxing.com/mooc-ans/api/work?workId=1&api=1"
assert resolve_work_target(direct, "1", "2", "3") == direct
print("6. 直链优先 OK")

# ---- 7. 无信息 → None（走兜底） ----
assert resolve_work_target("", "", "", "") is None
assert resolve_work_target("https://notice.chaoxing.com/x", "", "", "") is None
print("7. 无信息回落 OK")

# ---- 8. 只有 workId 时也能拼（课程/班级缺省） ----
url3 = resolve_work_target("", "", "", "42")
assert url3 is not None and "workId=42" in url3 and "courseid" not in url3
print("8. 仅 workId OK")

print("\nALL LAUNCHER CHECKS PASSED")
