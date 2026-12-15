package app.bottlenote.vision.domain;

/** 동시 실행 건수와 관리자별 분석 건수를 Pod 사이에서 함께 세는 포트. */
public interface AnalysisAdmission {

  /** 한도 안이면 동시 실행 자리를 잡고 관리자의 분석 건수를 하나 늘린다. 한도를 넘으면 아무것도 바꾸지 않는다. */
  Admission admit(Long adminId);

  void release(Admission.Granted granted);
}
