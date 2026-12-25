package app.bottlenote.vision.repository;

import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import lombok.extern.slf4j.Slf4j;

/** 한도 키와 같은 슬롯에서 요청 처리 전에 Redis 상태를 검사한다. 기준값은 모든 Pod가 공유한다. */
@Slf4j
final class RedisAdmissionHealth {
  private RedisAdmissionHealth() {}

  // 퇴거·주 노드 변경은 다음 한국 자정까지, 쓰기 거절만 관측한 경우에는 30초간 차단한다.
  private static final String CHECK =
      """
      local function health(mode)
        local info = redis.call('INFO', 'server', 'stats', 'errorstats')
        local id = info:match('run_id:(%x+)')
        local evicted = info:match('evicted_keys:(%d+)')
        local oom = info:match('errorstat_OOM:count=(%d+)') or '0'
        local uptime = tonumber(info:match('uptime_in_seconds:(%d+)'))
        if not id or not evicted or not uptime or info:find('ERRORSTATS_DISABLED') then return -4 end
        local old = redis.call('HMGET', KEYS[3], 'server', 'evicted', 'oom', 'until', 'reason')
        local blocked = tonumber(old[4] or '0')
        local reason = tonumber(old[5] or '-4')
        local today = math.floor((now + 32400000) / 86400000) * 86400000 - 32400000
        if old[1] and old[1] ~= id then
          blocked, reason = today + 86400000, -5
        elseif not old[1] and mode == 'strict' and now - uptime * 1000 > today then
          blocked, reason = today + 86400000, -6
        elseif (old[2] or '0') ~= evicted then
          blocked, reason = today + 86400000, -7
        elseif old[3] and old[3] ~= oom and now >= blocked then
          blocked, reason = now + 30000, -8
        end
        if old[1] ~= id or old[2] ~= evicted or old[3] ~= oom then
          redis.call('HSET', KEYS[3], 'server', id, 'evicted', evicted,
                     'oom', oom, 'until', blocked, 'reason', reason)
        end
        if now < blocked then return reason end
        return 0
      end
      """;

  static String guard(int modeIndex) {
    return CHECK
        + "local status = health(ARGV["
        + modeIndex
        + "])\nif status ~= 0 then return status end\n";
  }

  static String quotaGuard() {
    return CHECK + "local status = health(ARGV[1])\nif status ~= 0 then return {status} end\n";
  }

  static void check(long status) {
    if (status > -4) return;
    warn(status);
    throw new VisionException(VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE);
  }

  static void warn(long status) {
    String reason =
        switch ((int) status) {
          case -5 -> "MASTER_CHANGED";
          case -6 -> "RESTART_WITHOUT_BASELINE";
          case -7 -> "EVICTION";
          case -8 -> "OOM";
          default -> "UNKNOWN";
        };
    log.warn("[Vision] 분석 한도 보호로 요청을 거절했습니다 reason={}", reason);
  }
}
