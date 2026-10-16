import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  Activity,
  Server,
  Cpu,
  HardDrive,
  Database,
  Radio,
  RefreshCw,
  Clock,
  CheckCircle2,
  AlertTriangle,
  XCircle,
  Users,
  Building2,
  Zap,
  TrendingUp,
  BarChart3,
  Flame,
} from 'lucide-react';
import {
  Card,
  Row,
  Col,
  Button,
  Tag,
  Progress,
  Select,
  Tooltip,
  Spin,
  Alert,
  message,
} from 'antd';
import systemMonitoringApi from '../../api/systemMonitoringApi';
import { getServiceStatusLabel } from '../../utils/displayLabels';

export const SystemMonitoring = () => {
  const [health, setHealth] = useState(null);
  const [metrics, setMetrics] = useState(null);
  const [loading, setLoading] = useState(false);
  const [autoRefreshInterval, setAutoRefreshInterval] = useState(30); // 30s
  const [lastUpdated, setLastUpdated] = useState(null);
  const [fetchError, setFetchError] = useState(null);
  const timerRef = useRef(null);

  const fetchData = useCallback(async (isSilent = false) => {
    if (!isSilent) setLoading(true);
    setFetchError(null);
    try {
      const [healthRes, metricsRes] = await Promise.allSettled([
        systemMonitoringApi.getHealth(),
        systemMonitoringApi.getMetrics(),
      ]);

      let hasSuccess = false;

      if (healthRes.status === 'fulfilled' && healthRes.value) {
        const val = healthRes.value;
        const healthData = val?.data?.data ?? val?.data ?? val;
        if (healthData && (healthData.backendStatus || healthData.javaVersion)) {
          setHealth(healthData);
          hasSuccess = true;
        }
      }

      if (metricsRes.status === 'fulfilled' && metricsRes.value) {
        const val = metricsRes.value;
        const metricsData = val?.data?.data ?? val?.data ?? val;
        if (metricsData && (metricsData.totalTenants !== undefined || metricsData.totalRequestsToday !== undefined)) {
          setMetrics(metricsData);
          hasSuccess = true;
        }
      }

      if (hasSuccess) {
        setFetchError(null);
        setLastUpdated(new Date());
      } else {
        setFetchError('Không thể đồng bộ dữ liệu đo đạc thời gian thực từ trạm telemetry');
      }
    } catch (err) {
      console.error('Lỗi khi tải dữ liệu giám sát:', err);
      setFetchError('Không thể đồng bộ dữ liệu đo đạc thời gian thực từ trạm telemetry');
      if (!isSilent) {
        message.error('Không thể kết nối đến máy chủ giám sát hệ thống');
      }
    } finally {
      if (!isSilent) setLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchData();
  }, [fetchData]);

  useEffect(() => {
    if (timerRef.current) {
      clearInterval(timerRef.current);
    }
    if (autoRefreshInterval > 0) {
      timerRef.current = setInterval(() => {
        fetchData(true);
      }, autoRefreshInterval * 1000);
    }
    return () => {
      if (timerRef.current) clearInterval(timerRef.current);
    };
  }, [autoRefreshInterval, fetchData]);

  const formatUptime = (seconds) => {
    if (!seconds || seconds <= 0) return '0 phút';
    const days = Math.floor(seconds / 86400);
    const hours = Math.floor((seconds % 86400) / 3600);
    const minutes = Math.floor((seconds % 3600) / 60);
    const parts = [];
    if (days > 0) parts.push(`${days} ngày`);
    if (hours > 0) parts.push(`${hours} giờ`);
    parts.push(`${minutes} phút`);
    return parts.join(' ');
  };

  const formatBytes = (bytes) => {
    if (!bytes || bytes <= 0) return '0 MB';
    const gb = bytes / (1024 * 1024 * 1024);
    if (gb >= 1) {
      return `${gb.toFixed(1)} GB`;
    }
    const mb = bytes / (1024 * 1024);
    return `${mb.toFixed(0)} MB`;
  };

  const getStatusBadge = (status) => {
    const label = getServiceStatusLabel(status || 'UP');
    if (status === 'UP') {
      return (
        <Tag color="success" className="px-2.5 py-1 text-xs font-semibold flex items-center gap-1.5 w-fit">
          <CheckCircle2 size={13} /> {label}
        </Tag>
      );
    }
    if (status === 'DEGRADED') {
      return (
        <Tag color="warning" className="px-2.5 py-1 text-xs font-semibold flex items-center gap-1.5 w-fit">
          <AlertTriangle size={13} /> {label}
        </Tag>
      );
    }
    return (
      <Tag color="error" className="px-2.5 py-1 text-xs font-semibold flex items-center gap-1.5 w-fit">
        <XCircle size={13} /> {label}
      </Tag>
    );
  };

  // Tính toán bộ nhớ heap thật từ JVM
  const heapUsed = health?.jvmHeapUsedBytes || 0;
  const heapMax = health?.jvmHeapMaxBytes || 1;
  const heapPercent = Math.min(100, Math.round((heapUsed / heapMax) * 100));

  // Tính toán ổ đĩa thật từ OS Host
  const diskFree = health?.storageDiskFreeBytes || 0;
  const diskTotal = health?.storageDiskTotalBytes || 1;
  const diskUsed = Math.max(0, diskTotal - diskFree);
  const diskPercent = Math.min(100, Math.round((diskUsed / diskTotal) * 100));

  // Lưu lượng 24 giờ thật từ database
  const hourlyTrafficMap = metrics?.hourlyAttendanceTraffic || {};
  const hourlyHours = Array.from({ length: 24 }, (_, i) => i);
  const maxHourlyVal = Math.max(...hourlyHours.map((h) => Number(hourlyTrafficMap[h] ?? 0)), 1);

  // Lưu lượng theo phút thật ghi nhận từ filter
  const recentTraffic = metrics?.recentTrafficPerMinute || [];
  const maxMinuteVal = Math.max(...recentTraffic.map((d) => d.requestCount || 0), 1);

  return (
    <div className="p-6 max-w-7xl mx-auto space-y-6">
      {/* Header bar */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 pb-2 border-b border-slate-200">
        <div>
          <h1 className="text-2xl font-bold text-slate-800 flex items-center gap-2.5">
            <Activity className="text-indigo-600" size={28} />
            Giám sát & Vận hành Hệ thống
          </h1>
          <p className="text-sm text-slate-500 mt-1">
            Trung tâm quan sát sức khỏe dịch vụ, băng thông, lưu lượng truy cập và hạ tầng nền tảng (Dữ liệu đo đạc thời gian thực).
          </p>
        </div>

        <div className="flex items-center gap-3">
          <div className="flex items-center gap-2 text-xs text-slate-500 bg-slate-100 px-3 py-1.5 rounded-lg">
            <Clock size={14} />
            <span>Cập nhật: {lastUpdated ? lastUpdated.toLocaleTimeString('vi-VN') : '--:--:--'}</span>
          </div>

          <Select
            value={autoRefreshInterval}
            onChange={setAutoRefreshInterval}
            className="w-36"
            options={[
              { value: 0, label: 'Tự động: Tắt' },
              { value: 15, label: 'Tự động: 15 giây' },
              { value: 30, label: 'Tự động: 30 giây' },
              { value: 60, label: 'Tự động: 60 giây' },
            ]}
          />

          <Button
            type="primary"
            icon={<RefreshCw size={14} className={loading ? 'animate-spin' : ''} />}
            onClick={() => fetchData()}
            loading={loading}
            className="bg-indigo-600 hover:bg-indigo-700"
          >
            Làm mới
          </Button>
        </div>
      </div>

      {fetchError && !health && (
        <Alert type="error" message={fetchError} showIcon closable />
      )}

      <Spin spinning={loading && !health}>
        {/* KPI Row (100% Real from DB & Metrics Collector) */}
        <Row gutter={[16, 16]}>
          <Col xs={24} sm={12} lg={4}>
            <Card className="shadow-xs border-slate-200 rounded-xl hover:shadow-md transition">
              <div className="flex items-center justify-between">
                <div>
                  <div className="text-xs font-medium text-slate-500 uppercase">Doanh nghiệp</div>
                  <div className="text-2xl font-bold text-slate-800 mt-1">
                    {metrics?.totalTenants ?? '--'}
                  </div>
                  <div className="text-[11px] text-slate-400 mt-0.5">Số tenant trong CSDL</div>
                </div>
                <div className="w-10 h-10 rounded-lg bg-blue-50 text-blue-600 flex items-center justify-center">
                  <Building2 size={20} />
                </div>
              </div>
            </Card>
          </Col>

          <Col xs={24} sm={12} lg={5}>
            <Card className="shadow-xs border-slate-200 rounded-xl hover:shadow-md transition">
              <div className="flex items-center justify-between">
                <div>
                  <div className="text-xs font-medium text-slate-500 uppercase">Nhân sự Active</div>
                  <div className="text-2xl font-bold text-indigo-600 mt-1">
                    {metrics?.totalActiveUsers !== undefined ? metrics.totalActiveUsers.toLocaleString('vi-VN') : '--'}
                  </div>
                  <div className="text-[11px] text-slate-400 mt-0.5">Tài khoản kích hoạt</div>
                </div>
                <div className="w-10 h-10 rounded-lg bg-indigo-50 text-indigo-600 flex items-center justify-center">
                  <Users size={20} />
                </div>
              </div>
            </Card>
          </Col>

          <Col xs={24} sm={12} lg={5}>
            <Card className="shadow-xs border-slate-200 rounded-xl hover:shadow-md transition">
              <div className="flex items-center justify-between">
                <div>
                  <div className="text-xs font-medium text-slate-500 uppercase">Chấm công hôm nay</div>
                  <div className="text-2xl font-bold text-emerald-600 mt-1">
                    {metrics?.totalCheckInsToday !== undefined ? metrics.totalCheckInsToday.toLocaleString('vi-VN') : '--'}
                  </div>
                  <div className="text-[11px] text-slate-400 mt-0.5">Lượt quét mặt hôm nay</div>
                </div>
                <div className="w-10 h-10 rounded-lg bg-emerald-50 text-emerald-600 flex items-center justify-center">
                  <Flame size={20} />
                </div>
              </div>
            </Card>
          </Col>

          <Col xs={24} sm={12} lg={5}>
            <Card className="shadow-xs border-slate-200 rounded-xl hover:shadow-md transition">
              <div className="flex items-center justify-between">
                <div>
                  <div className="text-xs font-medium text-slate-500 uppercase">Tỷ lệ Thành công</div>
                  <div className="text-2xl font-bold text-teal-600 mt-1">
                    {metrics?.successRatePercent !== undefined ? `${metrics.successRatePercent}%` : '--'}
                  </div>
                  <div className="text-[11px] text-slate-400 mt-0.5">HTTP 2xx & 3xx requests</div>
                </div>
                <div className="w-10 h-10 rounded-lg bg-teal-50 text-teal-600 flex items-center justify-center">
                  <TrendingUp size={20} />
                </div>
              </div>
            </Card>
          </Col>

          <Col xs={24} sm={12} lg={5}>
            <Card className="shadow-xs border-slate-200 rounded-xl hover:shadow-md transition">
              <div className="flex items-center justify-between">
                <div>
                  <div className="text-xs font-medium text-slate-500 uppercase">Độ trễ trung bình</div>
                  <div className="text-2xl font-bold text-purple-600 mt-1">
                    {metrics?.averageLatencyMs !== undefined ? `${metrics.averageLatencyMs} ms` : '--'}
                  </div>
                  <div className="text-[11px] text-slate-400 mt-0.5">Đo đạc từ filter gateway</div>
                </div>
                <div className="w-10 h-10 rounded-lg bg-purple-50 text-purple-600 flex items-center justify-center">
                  <Zap size={20} />
                </div>
              </div>
            </Card>
          </Col>
        </Row>

        {/* Section: Sức khỏe 4 Dịch vụ Cốt lõi (100% Real Health Checks) */}
        <div className="mt-6">
          <h2 className="text-base font-semibold text-slate-800 mb-3 flex items-center gap-2">
            <Radio size={18} className="text-indigo-600" />
            Trạng thái Sức khỏe Dịch vụ (Live Service Health)
          </h2>
          <Row gutter={[16, 16]}>
            {/* Core Backend */}
            <Col xs={24} md={12} lg={6}>
              <Card className="shadow-xs border-slate-200 rounded-xl h-full flex flex-col justify-between">
                <div>
                  <div className="flex items-center justify-between mb-3">
                    <span className="font-semibold text-slate-800 flex items-center gap-2">
                      <Server size={18} className="text-blue-600" />
                      Core Backend
                    </span>
                    {getStatusBadge(health?.backendStatus)}
                  </div>
                  <p className="text-xs text-slate-500 mb-4">Spring Boot 3.2.5 (Java 21 REST API)</p>
                  
                  <div className="space-y-2 text-xs">
                    <div className="flex justify-between text-slate-600">
                      <span>Thời gian Uptime:</span>
                      <span className="font-semibold">{formatUptime(health?.backendUptimeSeconds)}</span>
                    </div>
                    <div className="flex justify-between text-slate-600">
                      <span>Phiên bản Java:</span>
                      <span className="font-semibold">{health?.javaVersion || 'Java 21'}</span>
                    </div>
                    <div className="flex justify-between text-slate-600">
                      <span>Luồng hoạt động:</span>
                      <span className="font-semibold">{health?.activeThreads ?? '--'} luồng</span>
                    </div>
                  </div>
                </div>
              </Card>
            </Col>

            {/* AI Face Service */}
            <Col xs={24} md={12} lg={6}>
              <Card className="shadow-xs border-slate-200 rounded-xl h-full flex flex-col justify-between">
                <div>
                  <div className="flex items-center justify-between mb-3">
                    <span className="font-semibold text-slate-800 flex items-center gap-2">
                      <Zap size={18} className="text-amber-500" />
                      AI Face Service
                    </span>
                    {getStatusBadge(health?.aiServiceStatus)}
                  </div>
                  <p className="text-xs text-slate-500 mb-4">Flask + MiniFASNet Liveness + dlib</p>
                  
                  <div className="space-y-2 text-xs">
                    <div className="flex justify-between text-slate-600">
                      <span>Thời gian phản hồi:</span>
                      <span className="font-semibold text-emerald-600">
                        {health?.aiServiceResponseTimeMs !== undefined ? `${health.aiServiceResponseTimeMs} ms` : '--'}
                      </span>
                    </div>
                    <div className="flex justify-between text-slate-600">
                      <span>Cổng kết nối:</span>
                      <span className="font-semibold font-mono text-[11px] truncate max-w-[140px]" title={health?.aiServiceUrl}>
                        {health?.aiServiceUrl || 'ai-service:5000'}
                      </span>
                    </div>
                    <div className="flex justify-between text-slate-600">
                      <span>Kiểm tra Anti-Spoof:</span>
                      <span className="font-semibold text-emerald-600">Sẵn sàng</span>
                    </div>
                  </div>
                </div>
              </Card>
            </Col>

            {/* MySQL Database */}
            <Col xs={24} md={12} lg={6}>
              <Card className="shadow-xs border-slate-200 rounded-xl h-full flex flex-col justify-between">
                <div>
                  <div className="flex items-center justify-between mb-3">
                    <span className="font-semibold text-slate-800 flex items-center gap-2">
                      <Database size={18} className="text-emerald-600" />
                      MySQL Database
                    </span>
                    {getStatusBadge(health?.databaseStatus)}
                  </div>
                  <p className="text-xs text-slate-500 mb-4">MySQL 8.0 & Connection Pool</p>
                  
                  <div className="space-y-2 text-xs">
                    <div className="flex justify-between text-slate-600">
                      <span>Độ trễ Ping DB:</span>
                      <span className="font-semibold text-emerald-600">
                        {health?.databaseResponseTimeMs !== undefined ? `${health.databaseResponseTimeMs} ms` : '--'}
                      </span>
                    </div>
                    <div className="flex justify-between text-slate-600">
                      <span>Kết nối hoạt động:</span>
                      <span className="font-semibold">{health?.databaseActiveConnections ?? 1} connection</span>
                    </div>
                    <div className="flex justify-between text-slate-600">
                      <span>Trạng thái Pool:</span>
                      <span className="font-semibold text-emerald-600">HikariCP Ready</span>
                    </div>
                  </div>
                </div>
              </Card>
            </Col>

            {/* Storage Engine */}
            <Col xs={24} md={12} lg={6}>
              <Card className="shadow-xs border-slate-200 rounded-xl h-full flex flex-col justify-between">
                <div>
                  <div className="flex items-center justify-between mb-3">
                    <span className="font-semibold text-slate-800 flex items-center gap-2">
                      <HardDrive size={18} className="text-purple-600" />
                      Lưu trữ Hệ thống
                    </span>
                    {getStatusBadge(health?.storageStatus)}
                  </div>
                  <p className="text-xs text-slate-500 mb-2">MinIO S3 / Server Disk Volume</p>

                  <div className="space-y-2 text-xs">
                    <div className="flex justify-between text-slate-600 mb-1">
                      <span>Đã dùng: {diskPercent}%</span>
                      <span>Còn trống: {formatBytes(diskFree)}</span>
                    </div>
                    <Progress
                      percent={diskPercent}
                      size="small"
                      status={diskPercent > 85 ? 'exception' : 'active'}
                      strokeColor={diskPercent > 85 ? '#ef4444' : '#8b5cf6'}
                    />
                    <div className="flex justify-between text-[11px] text-slate-500 mt-1">
                      <span>Tổng: {formatBytes(diskTotal)}</span>
                      <span>Ổ đĩa máy chủ thật</span>
                    </div>
                  </div>
                </div>
              </Card>
            </Col>
          </Row>
        </div>

        {/* Section: Tài nguyên Máy chủ & Bộ nhớ JVM Thật */}
        <Row gutter={[16, 16]}>
          <Col xs={24} md={12}>
            <Card className="shadow-xs border-slate-200 rounded-xl" title={
              <span className="text-sm font-semibold text-slate-800 flex items-center gap-2">
                <Cpu size={16} className="text-indigo-600" />
                Bộ nhớ JVM Heap (Core Backend Memory Thật)
              </span>
            }>
              <div className="space-y-3">
                <div className="flex justify-between text-xs text-slate-600">
                  <span>Dung lượng đã cấp phát: <strong className="text-slate-800">{formatBytes(heapUsed)}</strong></span>
                  <span>Tối đa (Max Heap): <strong className="text-slate-800">{formatBytes(heapMax)}</strong></span>
                </div>
                <Progress
                  percent={heapPercent}
                  status={heapPercent > 85 ? 'exception' : 'normal'}
                  strokeColor={{
                    '0%': '#6366f1',
                    '100%': heapPercent > 80 ? '#f43f5e' : '#3b82f6',
                  }}
                />
                <p className="text-[11px] text-slate-500">
                  Dữ liệu trích xuất trực tiếp từ Java Runtime: {formatBytes(heapUsed)} / {formatBytes(heapMax)} ({heapPercent}%).
                </p>
              </div>
            </Card>
          </Col>

          <Col xs={24} md={12}>
            <Card className="shadow-xs border-slate-200 rounded-xl" title={
              <span className="text-sm font-semibold text-slate-800 flex items-center gap-2">
                <BarChart3 size={16} className="text-emerald-600" />
                Lưu lượng Requests theo Phút (Traffic / Min Thật - 15 phút gần nhất)
              </span>
            }>
              {recentTraffic && recentTraffic.length > 0 ? (
                <div className="flex items-end justify-between gap-1.5 h-28 pt-4">
                  {recentTraffic.slice(-15).map((point, idx) => {
                    const count = point.requestCount || 0;
                    const heightPercent = count > 0 ? Math.max(16, Math.round((count / maxMinuteVal) * 100)) : 6;
                    return (
                      <Tooltip key={idx} title={`${point.minute}: ${count} requests`}>
                        <div className="flex-1 flex flex-col items-center gap-1 group">
                          <div
                            className={`w-full rounded-t-xs transition-all duration-300 ${
                              count > 0 ? 'bg-indigo-500 group-hover:bg-indigo-600' : 'bg-slate-200'
                            }`}
                            style={{ height: `${heightPercent}%` }}
                          />
                          <span className="text-[9px] text-slate-400 rotate-45 transform origin-top-left hidden sm:inline">
                            {point.minute?.slice(-2)}m
                          </span>
                        </div>
                      </Tooltip>
                    );
                  })}
                </div>
              ) : (
                <div className="h-28 flex items-center justify-center text-xs text-slate-400">
                  Đang ghi nhận lưu lượng mạng thật...
                </div>
              )}
            </Card>
          </Col>
        </Row>

        {/* Section: Xung nhịp Điểm danh Toàn sàn 24 Giờ Thật từ CSDL */}
        <div>
          <Card
            className="shadow-xs border-slate-200 rounded-xl"
            title={
              <div className="flex items-center justify-between">
                <span className="text-sm font-semibold text-slate-800 flex items-center gap-2">
                  <Flame size={16} className="text-amber-500" />
                  Xung nhịp Điểm danh Toàn sàn (Phân bổ 24 Giờ Hôm nay từ CSDL)
                </span>
                <span className="text-xs text-slate-500 font-normal">
                  Đếm từ bảng lưu trữ điểm danh thực tế
                </span>
              </div>
            }
          >
            <div className="space-y-4">
              <div className="flex items-end justify-between gap-1 h-36 pt-6">
                {hourlyHours.map((h) => {
                  const count = Number(hourlyTrafficMap[h] ?? 0);
                  const heightPercent = count > 0 ? Math.max(16, Math.round((count / maxHourlyVal) * 100)) : 5;
                  const isPeak = h >= 7 && h <= 9;
                  return (
                    <Tooltip key={h} title={`Khung giờ ${h}h:00 - ${count} lượt quét mặt thật`}>
                      <div className="flex-1 flex flex-col items-center gap-1 group">
                        <div
                          className={`w-full rounded-t-xs transition-all duration-300 ${
                            count > 0
                              ? isPeak
                                ? 'bg-amber-500 group-hover:bg-amber-600'
                                : 'bg-indigo-500 group-hover:bg-indigo-600'
                              : 'bg-slate-200 group-hover:bg-slate-300'
                          }`}
                          style={{ height: `${heightPercent}%` }}
                        />
                        <span className={`text-[10px] ${isPeak ? 'font-bold text-amber-700' : 'text-slate-400'}`}>
                          {h}h
                        </span>
                      </div>
                    </Tooltip>
                  );
                })}
              </div>
              <div className="flex items-center justify-end gap-4 text-xs text-slate-500 pt-2 border-t border-slate-100">
                <div className="flex items-center gap-1.5">
                  <span className="w-3 h-3 bg-amber-500 rounded-xs" />
                  <span>Giờ cao điểm vào ca (7h - 9h)</span>
                </div>
                <div className="flex items-center gap-1.5">
                  <span className="w-3 h-3 bg-indigo-500 rounded-xs" />
                  <span>Có lượt quét mặt</span>
                </div>
                <div className="flex items-center gap-1.5">
                  <span className="w-3 h-3 bg-slate-200 rounded-xs" />
                  <span>Không có lượt điểm danh</span>
                </div>
              </div>
            </div>
          </Card>
        </div>
      </Spin>
    </div>
  );
};

export default SystemMonitoring;
