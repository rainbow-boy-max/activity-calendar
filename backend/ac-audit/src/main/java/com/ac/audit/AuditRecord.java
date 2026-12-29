package com.ac.audit;
public class AuditRecord {
  public long ts; public String actor; public String actorRole; public String action;
  public String targetType; public String targetId; public int result; public String ip;
  public String traceId; public String detail; public String prevHash; public String rowHash; public int keyVer;
  public String canonical() { return ts+"|"+actor+"|"+actorRole+"|"+action+"|"+targetType+"|"+targetId+"|"+result+"|"+ip+"|"+traceId+"|"+(detail==null?"":detail); }
}
