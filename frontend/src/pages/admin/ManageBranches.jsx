import React, { useState, useEffect, useCallback, useRef } from 'react';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import { branchApi } from '../../api/branchApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { organizationApi } from '../../api/organizationApi';
import {
  Building2,
  Plus,
  Search,
  MapPin,
  Compass,
  Navigation,
  ExternalLink,
  Edit2,
  Trash2,
  Wifi,
  Network,
  Users2,
  RefreshCw,
  Loader2,
  FolderTree,
} from 'lucide-react';
import { getAccountStatusLabel, getVerificationModeLabel } from '../../utils/displayLabels';
import {
  Modal,
  Form,
  Input,
  InputNumber,
  Select,
  Switch,
  message,
  Popconfirm,
  Tag,
  Tooltip,
} from 'antd';
import { useAuth } from '../../context/AuthContext';

// Component trực quan hóa từng nút trong Cây cơ cấu tổ chức
const TreeNodeItem = ({
  node,
  level = 0,
  collapsedMap,
  toggleCollapse,
  onAddChild,
  onEdit,
  onViewDepts,
  canWriteOrg = true,
}) => {
  const hasChildren = node.children && node.children.length > 0;
  const isCollapsed = Boolean(collapsedMap[node.id]);

  return (
    <div className="relative select-none">
      <div className="group flex items-center justify-between py-2 px-3 rounded-xl hover:bg-slate-50 transition border border-transparent hover:border-slate-200">
        <div className="flex items-center gap-2.5">
          {/* Nút thu gọn / mở rộng hình vuông [-] / [+] */}
          {hasChildren ? (
            <button
              type="button"
              onClick={() => toggleCollapse(node.id)}
              className="w-4 h-4 rounded border border-slate-500 flex items-center justify-center text-[12px] font-mono font-bold text-slate-800 bg-white hover:bg-slate-100 hover:border-slate-800 transition flex-shrink-0 leading-none"
              title={isCollapsed ? 'Mở rộng đơn vị trực thuộc' : 'Thu gọn đơn vị trực thuộc'}
            >
              {isCollapsed ? '+' : '−'}
            </button>
          ) : (
            <span className="w-4 h-4 flex items-center justify-center text-slate-300 font-mono text-xs flex-shrink-0">
              └
            </span>
          )}

          {/* Tên đơn vị */}
          <div className="flex items-center gap-2">
            <span className="text-slate-800 font-medium text-sm">
              {node.branchName}
            </span>
            {node.isHeadquarters && (
              <span className="ml-1.5 px-2 py-0.5 text-[10px] font-bold bg-amber-100 text-amber-800 rounded">
                Trụ sở chính
              </span>
            )}
            {node.status === 'INACTIVE' ? (
              <span className="ml-1.5 px-2 py-0.5 text-[10px] font-medium bg-rose-50 text-rose-600 rounded border border-rose-200">
                Tạm ngừng
              </span>
            ) : (
              <span className="ml-1 px-1.5 py-0.5 text-[10px] text-slate-400 bg-slate-100 rounded">
                R={node.radiusMeters}m
              </span>
            )}
          </div>
        </div>

        {/* Các nút hành động nhanh khi hover */}
        <div className="opacity-0 group-hover:opacity-100 transition flex items-center gap-1">
          {canWriteOrg && (
            <>
              <Tooltip title="Thêm đơn vị con trực thuộc">
                <button
                  type="button"
                  onClick={() => onAddChild(node.id)}
                  className="p-1.5 hover:bg-indigo-50 text-slate-500 hover:text-indigo-600 rounded-lg transition"
                >
                  <Plus size={14} />
                </button>
              </Tooltip>
              <Tooltip title="Chỉnh sửa thông tin đơn vị">
                <button
                  type="button"
                  onClick={() => onEdit(node)}
                  className="p-1.5 hover:bg-slate-100 text-slate-500 hover:text-indigo-600 rounded-lg transition"
                >
                  <Edit2 size={13} />
                </button>
              </Tooltip>
            </>
          )}
          <Tooltip title="Xem cơ cấu phòng ban trực thuộc">
            <button
              type="button"
              onClick={() => onViewDepts(node)}
              className="p-1.5 hover:bg-slate-100 text-slate-500 hover:text-indigo-600 rounded-lg transition"
            >
              <Users2 size={13} />
            </button>
          </Tooltip>
        </div>
      </div>

      {/* Hiển thị danh sách con đệ quy */}
      {hasChildren && !isCollapsed && (
        <div className="border-l border-slate-200 ml-5 pl-2 my-0.5 space-y-0.5">
          {node.children.map((child) => (
            <TreeNodeItem
              key={child.id}
              node={child}
              level={level + 1}
              collapsedMap={collapsedMap}
              toggleCollapse={toggleCollapse}
              onAddChild={onAddChild}
              onEdit={onEdit}
              onViewDepts={onViewDepts}
              canWriteOrg={canWriteOrg}
            />
          ))}
        </div>
      )}
    </div>
  );
};

const CatalogBranchNode = ({ node, departments }) => (
  <li className="space-y-1">
    <span className="font-medium text-slate-800" title={node.branchName}>{node.branchName}</span>
    {departments.some((dept) => dept.branchId === node.id) && (
      <ul className="ml-5 border-l border-slate-200 pl-3 text-slate-600">
        {departments.filter((dept) => dept.branchId === node.id).map((dept) => (
          <li key={dept.id} title={dept.departmentName}>{dept.departmentName}</li>
        ))}
      </ul>
    )}
    {node.children.length > 0 && (
      <ul className="ml-5 border-l border-slate-200 pl-3 space-y-2">
        {node.children.map((child) => <CatalogBranchNode key={child.id} node={child} departments={departments} />)}
      </ul>
    )}
  </li>
);

// Component bản đồ tương tác trực quan Leaflet (Sử dụng CartoDB Voyager tiles từ OpenStreetMap, CDN không bị chặn tại VN)
const BranchMapPicker = ({ lat, lng, radius, onLocationChange }) => {
  const mapContainerRef = useRef(null);
  const mapInstanceRef = useRef(null);
  const markerRef = useRef(null);
  const circleRef = useRef(null);

  useEffect(() => {
    if (!mapContainerRef.current) return;

    if (!mapInstanceRef.current) {
      const initialLat = lat || 21.018396;
      const initialLng = lng || 105.80957;

      const map = L.map(mapContainerRef.current, {
        center: [initialLat, initialLng],
        zoom: 16,
        attributionControl: false,
      });

      // Lớp bản đồ Google Maps sắc nét, hỗ trợ tiếng Việt đầy đủ, 100% không watermark, không cần API Key
      L.tileLayer('https://{s}.google.com/vt/lyrs=m&x={x}&y={y}&z={z}', {
        maxZoom: 20,
        subdomains: ['mt0', 'mt1', 'mt2', 'mt3'],
      }).addTo(map);

      // Icon Pin đỏ tùy biến với SVG
      const customPinIcon = L.divIcon({
        className: 'custom-map-pin',
        html: `
          <div style="position: relative; width: 32px; height: 42px; transform: translate(-16px, -42px); cursor: grab; filter: drop-shadow(0 3px 4px rgba(0,0,0,0.35));">
            <svg viewBox="0 0 24 24" width="32" height="42" fill="none" xmlns="http://www.w3.org/2000/svg">
              <path d="M12 0C7.58 0 4 3.58 4 8C4 13.54 12 24 12 24C12 24 20 13.54 20 8C20 3.58 16.42 0 12 0Z" fill="#ef4444"/>
              <circle cx="12" cy="8" r="3.8" fill="#ffffff"/>
            </svg>
          </div>
        `,
        iconSize: [0, 0],
        iconAnchor: [0, 0],
      });

      const marker = L.marker([initialLat, initialLng], {
        icon: customPinIcon,
        draggable: true,
      }).addTo(map);

      marker.on('dragend', (e) => {
        const pos = e.target.getLatLng();
        onLocationChange(pos.lat, pos.lng);
      });
      markerRef.current = marker;

      // Vòng tròn Geofence trực quan
      const circle = L.circle([initialLat, initialLng], {
        radius: radius || 100,
        color: '#4f46e5',
        weight: 2,
        fillColor: '#6366f1',
        fillOpacity: 0.2,
      }).addTo(map);
      circleRef.current = circle;

      // Click vào bất kỳ vị trí nào trên bản đồ để chọn tọa độ
      map.on('click', (e) => {
        const { lat: clickLat, lng: clickLng } = e.latlng;
        onLocationChange(clickLat, clickLng);
      });

      mapInstanceRef.current = map;

      // Invalidate size sau khi Modal render
      setTimeout(() => {
        if (mapInstanceRef.current) {
          mapInstanceRef.current.invalidateSize();
        }
      }, 300);
    }

    return () => {
      if (mapInstanceRef.current) {
        mapInstanceRef.current.remove();
        mapInstanceRef.current = null;
      }
    };
  }, []);

  // Cập nhật marker, circle và map center khi lat, lng, radius từ form thay đổi
  useEffect(() => {
    if (!mapInstanceRef.current || !markerRef.current || !circleRef.current) return;
    if (lat && lng) {
      const currentPos = markerRef.current.getLatLng();
      const dist = Math.abs(currentPos.lat - lat) + Math.abs(currentPos.lng - lng);
      if (dist > 0.00001) {
        markerRef.current.setLatLng([lat, lng]);
        circleRef.current.setLatLng([lat, lng]);
        mapInstanceRef.current.panTo([lat, lng]);
      }
      if (circleRef.current.getRadius() !== (radius || 100)) {
        circleRef.current.setRadius(radius || 100);
      }
    }
  }, [lat, lng, radius]);

  return (
    <div className="relative">
      <div ref={mapContainerRef} className="w-full h-64 rounded-b-xl z-0" style={{ minHeight: '250px' }} />
      <div className="absolute top-2 left-2 z-10 bg-white/90 backdrop-blur-xs px-2.5 py-1 rounded-md text-[11px] font-medium text-slate-700 shadow-xs border border-slate-200 pointer-events-none">
        💡 Hướng dẫn: Nhấp chuột hoặc kéo thả ghim đỏ trên bản đồ để xác định tâm hàng rào Geofence
      </div>
    </div>
  );
};

export const ManageBranches = () => {
  const { hasPermission } = useAuth();
  const canWriteOrg = hasPermission('org:write');
  const [branches, setBranches] = useState([]);
  const [catalogDepartments, setCatalogDepartments] = useState([]);
  const [loading, setLoading] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [activeTab, setActiveTab] = useState('tree'); // 'tree' (Cây tổ chức) | 'list' (Danh sách)
  const [collapsedMap, setCollapsedMap] = useState({});

  // Thu gọn / mở rộng các nút cây tổ chức
  const toggleCollapse = (id) => {
    setCollapsedMap((prev) => ({
      ...prev,
      [id]: !prev[id],
    }));
  };

  const expandAll = () => setCollapsedMap({});
  const collapseAll = () => {
    const next = {};
    branches.forEach((b) => {
      next[b.id] = true;
    });
    setCollapsedMap(next);
  };

  // Xây dựng cấu trúc cây cơ cấu tổ chức phân cấp
  const buildBranchTree = (list) => {
    const map = {};
    const roots = [];
    list.forEach((item) => {
      map[item.id] = { ...item, children: [] };
    });
    list.forEach((item) => {
      if (item.parentId && map[item.parentId]) {
        map[item.parentId].children.push(map[item.id]);
      } else {
        roots.push(map[item.id]);
      }
    });
    return roots;
  };

  // Modal Add/Edit
  const [modalOpen, setModalOpen] = useState(false);
  const [editingBranch, setEditingBranch] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();

  // Watch lat/lng/radius for Map Preview
  const [currentLat, setCurrentLat] = useState(21.0183965);
  const [currentLng, setCurrentLng] = useState(105.8095706);
  const [currentRadius, setCurrentRadius] = useState(100);

  // 3rd-party Nominatim OpenStreetMap Search State
  const [locationSearchText, setLocationSearchText] = useState('');
  const [searchingLocation, setSearchingLocation] = useState(false);
  const [locationResults, setLocationResults] = useState([]);
  const [showLocationDropdown, setShowLocationDropdown] = useState(false);
  const searchTimeoutRef = useRef(null);

  // Modal xem danh sách phòng ban trực thuộc
  const [deptModalOpen, setDeptModalOpen] = useState(false);
  const [selectedBranchDepts, setSelectedBranchDepts] = useState([]);
  const [loadingDepts, setLoadingDepts] = useState(false);
  const [activeBranchName, setActiveBranchName] = useState('');

  // Tải danh sách chi nhánh
  const loadBranches = useCallback(async () => {
    setLoading(true);
    try {
      if (canWriteOrg) {
        const data = await branchApi.getAllBranches(false);
        setBranches(data || []);
        setCatalogDepartments([]);
      } else {
        const catalog = await organizationApi.getCatalog();
        setBranches(catalog?.branches || []);
        setCatalogDepartments(catalog?.departments || []);
      }
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.organization.loadBranchesFailed));
    } finally {
      setLoading(false);
    }
  }, [canWriteOrg]);

  useEffect(() => {
    loadBranches();
  }, [loadBranches]);

  // Reverse Geocoding: Tra cứu tên địa chỉ từ tọa độ (Ưu tiên Photon, fallback Nominatim)
  const reverseGeocode = async (lat, lng) => {
    try {
      // 1. Thử qua Photon Komoot trước (dữ liệu OSM, không bị ISP VN chặn)
      const photonRevUrl = `https://photon.komoot.io/reverse?lon=${lng}&lat=${lat}`;
      const res = await fetch(photonRevUrl);
      if (res.ok) {
        const data = await res.json();
        if (data?.features?.[0]?.properties) {
          const p = data.features[0].properties;
          const name = p.name || '';
          const fullAddr = [
            name,
            p.housenumber ? `Số ${p.housenumber}` : '',
            p.street,
            p.district,
            p.city || p.state,
            p.country,
          ]
            .filter(Boolean)
            .join(', ');
          if (fullAddr) {
            form.setFieldsValue({ address: fullAddr });
            return;
          }
        }
      }
    } catch (e) {
      console.warn('Photon reverse geocoding thất bại, thử Nominatim:', e);
    }

    try {
      // 2. Fallback Nominatim nếu có thể
      const nomRevUrl = `https://nominatim.openstreetmap.org/reverse?format=json&lat=${lat}&lon=${lng}`;
      const res = await fetch(nomRevUrl, { headers: { 'Accept-Language': 'vi' } });
      if (res.ok) {
        const data = await res.json();
        if (data && data.display_name) {
          form.setFieldsValue({ address: data.display_name });
        }
      }
    } catch (e) {
      console.warn('Lỗi reverse geocoding:', e);
    }
  };

  // Tìm kiếm địa điểm (Ưu tiên Photon Komoot API - dữ liệu OpenStreetMap, nhanh, không bị chặn)
  const handleSearchLocation = (query) => {
    setLocationSearchText(query);
    if (searchTimeoutRef.current) {
      clearTimeout(searchTimeoutRef.current);
    }

    if (!query || query.trim().length < 2) {
      setLocationResults([]);
      setShowLocationDropdown(false);
      return;
    }

    searchTimeoutRef.current = setTimeout(async () => {
      setSearchingLocation(true);
      try {
        // Thử Photon API
        const photonUrl = `https://photon.komoot.io/api/?q=${encodeURIComponent(query.trim())}&limit=6`;
        const res = await fetch(photonUrl);
        if (res.ok) {
          const data = await res.json();
          if (data && data.features && data.features.length > 0) {
            const formatted = data.features.map((feat) => {
              const p = feat.properties || {};
              const coords = feat.geometry?.coordinates || [0, 0];
              const name = p.name || p.street || 'Địa điểm';
              const fullAddress = [
                name,
                p.housenumber ? `Số ${p.housenumber}` : '',
                p.street,
                p.district,
                p.city || p.state,
                p.country,
              ]
                .filter(Boolean)
                .join(', ');
              return {
                lat: coords[1],
                lon: coords[0],
                name: name,
                display_name: fullAddress || name,
              };
            });
            setLocationResults(formatted);
            setShowLocationDropdown(true);
            setSearchingLocation(false);
            return;
          }
        }
      } catch (err) {
        console.warn('Photon search lỗi, chuyển sang Nominatim fallback:', err);
      }

      // Fallback Nominatim
      try {
        const url = `https://nominatim.openstreetmap.org/search?format=json&q=${encodeURIComponent(
          query.trim()
        )}&countrycodes=vn&limit=6&addressdetails=1`;
        const res = await fetch(url, { headers: { 'Accept-Language': 'vi' } });
        if (res.ok) {
          const data = await res.json();
          setLocationResults(data || []);
          setShowLocationDropdown(true);
        }
      } catch (err) {
        console.error('Lỗi tìm kiếm địa điểm:', err);
      } finally {
        setSearchingLocation(false);
      }
    }, 400);
  };

  // Chọn 1 địa điểm từ danh sách gợi ý
  const handleSelectLocationResult = (item) => {
    const lat = parseFloat(item.lat);
    const lng = parseFloat(item.lon);

    form.setFieldsValue({
      address: item.display_name,
      latitude: Number(lat.toFixed(6)),
      longitude: Number(lng.toFixed(6)),
    });

    setCurrentLat(lat);
    setCurrentLng(lng);
    setShowLocationDropdown(false);
    setLocationSearchText('');
    message.success(`Đã định vị địa điểm: ${item.name || item.display_name}`);
  };

  // Xử lý khi người dùng click hoặc kéo thả ghim trên bản đồ Leaflet
  const handleMapLocationChange = (lat, lng) => {
    const roundLat = Number(lat.toFixed(6));
    const roundLng = Number(lng.toFixed(6));

    form.setFieldsValue({
      latitude: roundLat,
      longitude: roundLng,
    });
    setCurrentLat(roundLat);
    setCurrentLng(roundLng);
    reverseGeocode(roundLat, roundLng);
  };

  // Lấy vị trí GPS hiện tại của thiết bị (Browser Geolocation API)
  const handleGetCurrentLocation = () => {
    if (!navigator.geolocation) {
      message.error('Trình duyệt hiện tại không hỗ trợ giao thức định vị Geolocation API!');
      return;
    }

    message.loading({ content: 'Hệ thống đang truy vấn tọa độ GPS thiết bị...', key: 'gps_locating' });

    navigator.geolocation.getCurrentPosition(
      async (pos) => {
        const lat = pos.coords.latitude;
        const lng = pos.coords.longitude;
        const acc = pos.coords.accuracy;

        const roundLat = Number(lat.toFixed(6));
        const roundLng = Number(lng.toFixed(6));

        form.setFieldsValue({
          latitude: roundLat,
          longitude: roundLng,
        });
        setCurrentLat(roundLat);
        setCurrentLng(roundLng);

        message.success({
          content: `Xác định tọa độ GPS thành công (Độ chính xác: ±${Math.round(acc)}m)`,
          key: 'gps_locating',
        });

        // Tự động tìm địa chỉ tương ứng từ tọa độ thực tế
        await reverseGeocode(roundLat, roundLng);
      },
      (err) => {
        message.error({
          content: `Không thể truy cập tọa độ GPS: ${err.message}. Vui lòng cấp quyền truy cập vị trí trên trình duyệt!`,
          key: 'gps_locating',
        });
      },
      { enableHighAccuracy: true, timeout: 10000, maximumAge: 0 }
    );
  };

  // Danh sách các chi nhánh hợp lệ có thể làm đơn vị cấp trên (loại trừ chính nó và các con cháu)
  const getAvailableParents = () => {
    if (!editingBranch) return branches;
    const descendantIds = new Set();
    const findDescendants = (pid) => {
      branches.forEach((b) => {
        if (b.parentId === pid && !descendantIds.has(b.id)) {
          descendantIds.add(b.id);
          findDescendants(b.id);
        }
      });
    };
    findDescendants(editingBranch.id);
    return branches.filter((b) => b.id !== editingBranch.id && !descendantIds.has(b.id));
  };

  // Mở modal thêm mới (hỗ trợ truyền sẵn parentBranchId khi bấm thêm từ nút cây tổ chức)
  const handleOpenAdd = (parentBranchId = null) => {
    setEditingBranch(null);
    form.resetFields();
    form.setFieldsValue({
      branchCode: '',
      branchName: '',
      address: '',
      latitude: 21.0183965,
      longitude: 105.8095706,
      radiusMeters: 100,
      accuracyToleranceMeters: 50,
      maxAllowedAccuracy: 150,
      verificationMode: 'GPS_OR_IP',
      parentId: parentBranchId || null,
      isHeadquarters: false,
      status: 'ACTIVE',
    });
    setCurrentLat(21.0183965);
    setCurrentLng(105.8095706);
    setCurrentRadius(100);
    setModalOpen(true);
  };

  // Mở modal sửa
  const handleOpenEdit = (branch) => {
    setEditingBranch(branch);
    form.resetFields();
    form.setFieldsValue({
      branchCode: branch.branchCode,
      branchName: branch.branchName,
      address: branch.address,
      latitude: branch.latitude,
      longitude: branch.longitude,
      radiusMeters: branch.radiusMeters || 100,
      accuracyToleranceMeters: branch.accuracyToleranceMeters || 50,
      maxAllowedAccuracy: branch.maxAllowedAccuracy || 150,
      allowedIpRanges: branch.allowedIpRanges || '',
      wifiSsid: branch.wifiSsid || '',
      verificationMode: branch.verificationMode || 'GPS_OR_IP',
      parentId: branch.parentId || null,
      isHeadquarters: branch.isHeadquarters || false,
      status: branch.status || 'ACTIVE',
    });
    setCurrentLat(branch.latitude);
    setCurrentLng(branch.longitude);
    setCurrentRadius(branch.radiusMeters || 100);
    setModalOpen(true);
  };

  // Lưu chi nhánh (Tạo hoặc Sửa)
  const handleSubmit = async (values) => {
    setSubmitting(true);
    try {
      const payload = {
        branchCode: values.branchCode?.trim()?.toUpperCase(),
        branchName: values.branchName?.trim(),
        address: values.address?.trim(),
        latitude: Number(values.latitude),
        longitude: Number(values.longitude),
        radiusMeters: Number(values.radiusMeters || 100),
        accuracyToleranceMeters: Number(values.accuracyToleranceMeters || 50),
        maxAllowedAccuracy: Number(values.maxAllowedAccuracy || 150),
        allowedIpRanges: values.allowedIpRanges?.trim() || null,
        wifiSsid: values.wifiSsid?.trim() || null,
        verificationMode: values.verificationMode || 'GPS_OR_IP',
        parentId: values.isHeadquarters ? null : (values.parentId || null),
        isHeadquarters: Boolean(values.isHeadquarters),
        status: values.status || 'ACTIVE',
      };

      if (editingBranch) {
        await branchApi.updateBranch(editingBranch.id, payload);
        message.success('Cập nhật thông tin chi nhánh thành công!');
      } else {
        await branchApi.createBranch(payload);
        message.success('Thêm mới chi nhánh thành công!');
      }

      setModalOpen(false);
      loadBranches();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.organization.saveBranchFailed));
    } finally {
      setSubmitting(false);
    }
  };

  // Vô hiệu hóa chi nhánh
  const handleDelete = async (id) => {
    try {
      await branchApi.deleteBranch(id);
      message.success('Đã ngừng hoạt động chi nhánh thành công!');
      loadBranches();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.organization.deleteBranchFailed));
    }
  };

  // Xem danh sách phòng ban trực thuộc
  const handleViewDepartments = async (branch) => {
    if (!canWriteOrg) {
      setSelectedBranchDepts(catalogDepartments.filter((dept) => dept.branchId === branch.id));
      setActiveBranchName(branch.branchName);
      setDeptModalOpen(true);
      return;
    }
    setActiveBranchName(branch.branchName);
    setDeptModalOpen(true);
    setLoadingDepts(true);
    try {
      const depts = await branchApi.getBranchDepartments(branch.id);
      setSelectedBranchDepts(depts || []);
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.organization.loadBranchDeptsFailed));
    } finally {
      setLoadingDepts(false);
    }
  };

  // Lọc chi nhánh theo từ khóa
  const filteredBranches = branches.filter((b) => {
    if (!searchQuery.trim()) return true;
    const q = searchQuery.toLowerCase();
    return (
      b.branchCode?.toLowerCase().includes(q) ||
      b.branchName?.toLowerCase().includes(q) ||
      b.address?.toLowerCase().includes(q)
    );
  });

  if (!canWriteOrg) {
    return (
      <div className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5">
        <div className="flex items-center justify-between gap-3">
          <h2 className="text-xl font-bold text-slate-800">Cơ cấu chi nhánh và phòng ban</h2>
          <button type="button" onClick={loadBranches} disabled={loading} className="rounded-lg bg-slate-100 px-3 py-2 text-xs font-semibold text-slate-700">Làm mới</button>
        </div>
        {loading ? <p className="text-sm text-slate-500">Đang tải danh mục tổ chức...</p> : branches.length === 0 ? (
          <p className="text-sm text-slate-500">Chưa có dữ liệu tổ chức.</p>
        ) : (
          <ul className="space-y-3 text-sm">
            {buildBranchTree(branches).map((root) => <CatalogBranchNode key={root.id} node={root} departments={catalogDepartments} />)}
          </ul>
        )}
      </div>
    );
  }

  return (
    <div className="space-y-6 pb-12">
      {/* Top Banner / Controls */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <Building2 className="text-indigo-600" size={24} />
            <span>Quản Lý Cơ Cấu Tổ Chức & Hàng Rào Địa Lý (Geofence)</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Thiết lập sơ đồ cây tổ chức phân cấp, cấu hình bán kính hàng rào chấm công (Geofence) và hạ tầng mạng từng cơ sở.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            onClick={loadBranches}
            disabled={loading}
            className="inline-flex items-center gap-1.5 px-3 py-2 bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-xl text-xs font-semibold transition"
          >
            <RefreshCw size={15} className={loading ? 'animate-spin' : ''} />
            <span>Làm mới dữ liệu</span>
          </button>
          {canWriteOrg && (
            <button
              onClick={() => handleOpenAdd()}
              className="inline-flex items-center gap-1.5 px-4 py-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-xl text-xs font-semibold shadow-sm transition"
            >
              <Plus size={16} />
              <span>Thêm đơn vị</span>
            </button>
          )}
        </div>
      </div>

      {/* Navigation Tabs (Danh sách | Cây tổ chức) */}
      <div className="flex items-center justify-between border-b border-slate-200 px-1">
        <div className="flex items-center gap-6">
          <button
            type="button"
            onClick={() => setActiveTab('list')}
            className={`pb-3 text-xs font-semibold transition relative flex items-center gap-2 ${
              activeTab === 'list'
                ? 'text-indigo-600 font-bold border-b-2 border-indigo-600'
                : 'text-slate-500 hover:text-slate-800'
            }`}
          >
            <span>Danh sách đơn vị</span>
            <span
              className={`text-[11px] px-2 py-0.5 rounded-full font-semibold transition ${
                activeTab === 'list'
                  ? 'bg-indigo-50 text-indigo-700'
                  : 'bg-slate-100 text-slate-600'
              }`}
            >
              {branches.length}
            </span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('tree')}
            className={`pb-3 text-xs font-semibold transition relative flex items-center gap-1.5 ${
              activeTab === 'tree'
                ? 'text-indigo-600 font-bold border-b-2 border-indigo-600'
                : 'text-slate-500 hover:text-slate-800'
            }`}
          >
            <FolderTree size={15} />
            <span>Cây tổ chức</span>
          </button>
        </div>
      </div>

      {/* TAB 1: CÂY TỔ CHỨC */}
      {activeTab === 'tree' && (
        <div className="bg-white p-6 rounded-2xl border border-slate-200 shadow-xs">
          <div className="flex items-center justify-between pb-3 mb-4 border-b border-slate-100">
            <div className="flex items-center gap-2">
              <span className="text-xs font-bold text-slate-700 uppercase tracking-wider">
                SƠ ĐỒ CÂY CƠ CẤU TỔ CHỨC ĐƠN VỊ & CHI NHÁNH
              </span>
              <span className="text-[11px] px-2 py-0.5 rounded-full bg-slate-100 text-slate-600 font-semibold font-mono">
                {branches.length} đơn vị
              </span>
            </div>
            <div className="flex items-center gap-2 text-xs">
              <button
                type="button"
                onClick={expandAll}
                className="px-2.5 py-1 text-slate-600 hover:bg-slate-100 rounded-lg transition font-medium"
              >
                Mở rộng tất cả
              </button>
              <button
                type="button"
                onClick={collapseAll}
                className="px-2.5 py-1 text-slate-600 hover:bg-slate-100 rounded-lg transition font-medium"
              >
                Thu gọn tất cả
              </button>
            </div>
          </div>

          {loading ? (
            <div className="py-12 text-center text-slate-400 text-xs">
              <Loader2 className="animate-spin inline-block mr-2" size={18} />
              Hệ thống đang tải sơ đồ cây tổ chức...
            </div>
          ) : branches.length === 0 ? (
            <div className="py-12 text-center text-slate-400 text-xs">
              Chưa có dữ liệu cơ cấu tổ chức chi nhánh. Bấm "+ Thêm đơn vị" để bắt đầu thiết lập.
            </div>
          ) : (
            <div className="space-y-1 py-1">
              {buildBranchTree(branches).map((rootNode) => (
                <TreeNodeItem
                  key={rootNode.id}
                  node={rootNode}
                  level={0}
                  collapsedMap={collapsedMap}
                  toggleCollapse={toggleCollapse}
                  onAddChild={(parentId) => handleOpenAdd(parentId)}
                  onEdit={handleOpenEdit}
                  onViewDepts={handleViewDepartments}
                  canWriteOrg={canWriteOrg}
                />
              ))}
            </div>
          )}
        </div>
      )}

      {/* TAB 2: DANH SÁCH BẢNG DỮ LIỆU */}
      {activeTab === 'list' && (
        <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden">
          {/* Table Toolbar / Controls */}
          <div className="p-4 border-b border-slate-100 flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-slate-50/50">
            <div className="relative max-w-md w-full">
              <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-slate-400">
                <Search size={15} />
              </div>
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Tìm kiếm theo mã định danh, tên chi nhánh hoặc địa chỉ..."
                className="block w-full pl-9 pr-3 py-2 bg-white border border-slate-200 rounded-xl text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500 text-slate-800 placeholder-slate-400 shadow-xs"
              />
            </div>
            <div className="text-xs text-slate-500 font-medium">
              Đang hiển thị <span className="font-semibold text-slate-700">{filteredBranches.length}</span> / {branches.length} đơn vị
            </div>
          </div>

          {/* Table Container */}
          <div className="overflow-x-auto w-full max-w-full">
            <table className="w-full min-w-[850px] text-left text-xs">
              <thead>
                <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                  <th className="w-[17%] py-3 px-2 sm:px-3 whitespace-nowrap">Chi nhánh</th>
                  <th className="w-[14%] py-3 px-2 sm:px-3 whitespace-nowrap">Trực thuộc</th>
                  <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Địa chỉ & Vị trí</th>
                  <th className="w-[9%] py-3 px-2 sm:px-3 whitespace-nowrap">Bán kính</th>
                  <th className="w-[13%] py-3 px-2 sm:px-3 whitespace-nowrap">Kiểm soát</th>
                  <th className="w-[10%] py-3 px-2 sm:px-3 whitespace-nowrap">Phòng ban</th>
                  <th className="w-[9%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Trạng thái</th>
                  <th className="w-[6%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {loading ? (
                  <tr>
                    <td colSpan={8} className="py-12 text-center text-slate-400">
                      <Loader2 className="animate-spin inline-block mr-2" size={18} />
                      Hệ thống đang tải danh mục chi nhánh...
                    </td>
                  </tr>
                ) : filteredBranches.length === 0 ? (
                  <tr>
                    <td colSpan={8} className="py-12 text-center text-slate-400">
                      Không có dữ liệu chi nhánh phù hợp với điều kiện tìm kiếm.
                    </td>
                  </tr>
                ) : (
                  filteredBranches.map((b) => (
                    <tr key={b.id} className="hover:bg-slate-50/80 transition">
                      <td className="py-3 px-2 sm:px-3 min-w-0">
                        <div className="flex items-center gap-1.5 flex-wrap">
                          <span className="font-bold text-slate-800 text-xs truncate max-w-[140px] xl:max-w-none" title={b.branchName}>
                            {b.branchName}
                          </span>
                          {b.isHeadquarters && (
                            <span className="px-1.5 py-0.2 text-[9px] font-bold bg-amber-100 text-amber-800 rounded flex-shrink-0 whitespace-nowrap">
                              Trụ sở
                            </span>
                          )}
                        </div>
                      </td>

                      <td className="py-3 px-2 sm:px-3 min-w-0">
                        {b.parentId && b.parentName ? (
                          <div className="text-slate-700 text-xs truncate" title={`Trực thuộc: ${b.parentName}`}>
                            <span className="text-slate-600">{b.parentName}</span>
                          </div>
                        ) : (
                          <span className="text-slate-400 text-xs">—</span>
                        )}
                      </td>

                      <td className="py-3 px-2 sm:px-3 min-w-0">
                        <div className="text-slate-700 text-xs truncate max-w-[200px] xl:max-w-[280px]" title={b.address}>
                          {b.address}
                        </div>
                        <div className="text-[10px] text-slate-400 flex items-center gap-1 mt-0.5 whitespace-nowrap">
                          <span className="inline-flex items-center gap-1 text-emerald-600 font-medium">
                            <MapPin size={10} />
                            Đã ghim vị trí
                          </span>
                          <a
                            href={`https://www.google.com/maps?q=${b.latitude},${b.longitude}`}
                            target="_blank"
                            rel="noreferrer"
                            className="text-indigo-500 hover:text-indigo-700 inline-flex items-center gap-0.5"
                            title="Xem vị trí trên Google Maps"
                          >
                            <ExternalLink size={10} />
                            <span className="font-medium">Xem bản đồ</span>
                          </a>
                        </div>
                      </td>

                      <td className="py-3 px-2 sm:px-3 whitespace-nowrap">
                        <div className="font-semibold text-slate-800 text-xs">
                          {b.radiusMeters}m
                        </div>
                        <div className="text-[10px] text-slate-400">
                          ±{b.maxAllowedAccuracy || 150}m
                        </div>
                      </td>

                      <td className="py-3 px-2 sm:px-3 min-w-0">
                        <span className={`inline-flex items-center px-1.5 py-0.5 rounded text-[10px] font-medium whitespace-nowrap ${
                          b.verificationMode === 'GPS_OR_IP'
                            ? 'bg-blue-50 text-blue-700 border border-blue-200'
                            : b.verificationMode === 'GPS_ONLY'
                            ? 'bg-amber-50 text-amber-700 border border-amber-200'
                            : b.verificationMode === 'IP_ONLY'
                            ? 'bg-purple-50 text-purple-700 border border-purple-200'
                            : 'bg-indigo-50 text-indigo-700 border border-indigo-200'
                        }`}>
                          {getVerificationModeLabel(b.verificationMode)}
                        </span>
                        {b.wifiSsid && (
                          <div className="text-[9px] text-slate-400 mt-0.5 truncate max-w-[110px]" title={`SSID: ${b.wifiSsid}`}>
                            SSID: {b.wifiSsid}
                          </div>
                        )}
                      </td>

                      <td className="py-3 px-2 sm:px-3 whitespace-nowrap">
                        <button
                          onClick={() => handleViewDepartments(b)}
                          className="px-2.5 py-1 bg-slate-100 hover:bg-indigo-50 hover:text-indigo-600 text-slate-700 rounded-lg text-xs font-medium transition border border-slate-200"
                          title="Xem danh sách phòng ban trực thuộc"
                        >
                          Phòng ban
                        </button>
                      </td>

                      <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">
                        <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-medium ${
                          b.status === 'ACTIVE' ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-600'
                        }`}>
                          {getAccountStatusLabel(b.status)}
                        </span>
                      </td>

                      <td className="py-3 px-2 sm:px-3 text-right whitespace-nowrap">
                        {canWriteOrg ? (
                          <div className="flex items-center justify-end gap-1">
                            <Tooltip title="Thêm đơn vị con trực thuộc">
                              <button
                                onClick={() => handleOpenAdd(b.id)}
                                className="p-1 hover:bg-indigo-50 text-slate-400 hover:text-indigo-600 rounded transition"
                              >
                                <Plus size={14} />
                              </button>
                            </Tooltip>
                            <Tooltip title="Chỉnh sửa thông tin">
                              <button
                                onClick={() => handleOpenEdit(b)}
                                className="p-1 hover:bg-slate-100 text-slate-500 hover:text-indigo-600 rounded transition"
                              >
                                <Edit2 size={13} />
                              </button>
                            </Tooltip>
                            <Popconfirm
                              title="Ngừng hoạt động chi nhánh?"
                              description="Nhân sự trực thuộc chi nhánh này sẽ không thể điểm danh."
                              onConfirm={() => handleDelete(b.id)}
                              okText="Xác nhận"
                              cancelText="Hủy"
                              okButtonProps={{ danger: true }}
                            >
                              <Tooltip title="Ngừng hoạt động">
                                <button className="p-1 hover:bg-rose-50 text-slate-400 hover:text-rose-600 rounded transition">
                                  <Trash2 size={13} />
                                </button>
                              </Tooltip>
                            </Popconfirm>
                          </div>
                        ) : (
                          <span className="text-[11px] text-slate-400 italic">Chỉ xem</span>
                        )}
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Modal Add / Edit Branch */}
      <Modal
        title={
          <div className="flex items-center gap-2 text-slate-800 font-bold text-base pb-2 border-b border-slate-100">
            <Building2 className="text-indigo-600" size={20} />
            <span>{editingBranch ? 'Cập Nhật Thông Tin Chi Nhánh' : 'Thêm Mới Chi Nhánh Cơ Sở'}</span>
          </div>
        }
        open={modalOpen}
        onCancel={() => setModalOpen(false)}
        footer={null}
        width={780}
        destroyOnHidden
      >
        <Form
          form={form}
          layout="vertical"
          onFinish={handleSubmit}
          className="pt-3 space-y-4"
          onValuesChange={(changed) => {
            if (changed.latitude !== undefined) setCurrentLat(Number(changed.latitude) || 21.0);
            if (changed.longitude !== undefined) setCurrentLng(Number(changed.longitude) || 105.8);
            if (changed.radiusMeters !== undefined) setCurrentRadius(Number(changed.radiusMeters) || 100);
          }}
        >
          {/* Section 1: Thông tin cơ bản */}
          <div className="bg-slate-50 p-4 rounded-xl border border-slate-200">
            <h4 className="text-xs font-bold text-slate-700 uppercase tracking-wider mb-3">
              1. Thông tin định danh chi nhánh
            </h4>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              <Form.Item
                name="branchCode"
                label="Mã định danh chi nhánh (Viết tắt)"
                rules={[{ required: true, message: 'Vui lòng nhập mã chi nhánh!' }]}
              >
                <Input placeholder="Ví dụ: HN-HQ, DN-B1, HCM-B2" className="uppercase font-mono" />
              </Form.Item>

              <Form.Item
                name="branchName"
                label="Tên chi nhánh cơ sở"
                rules={[{ required: true, message: 'Vui lòng nhập tên chi nhánh!' }]}
              >
                <Input placeholder="Ví dụ: Trụ sở chính Hà Nội, Chi nhánh Đà Nẵng..." />
              </Form.Item>
            </div>

            {/* Đơn vị cấp trên trực thuộc */}
            <Form.Item
              noStyle
              shouldUpdate={(prevValues, currentValues) => prevValues.isHeadquarters !== currentValues.isHeadquarters}
            >
              {({ getFieldValue }) => {
                const isHq = getFieldValue('isHeadquarters');
                return (
                  <Form.Item
                    name="parentId"
                    label="Đơn vị / Chi nhánh cấp trên (Trực thuộc)"
                    tooltip="Chọn đơn vị cấp trên trực tiếp quản lý cơ sở này trong cây cơ cấu tổ chức. Trụ sở chính không trực thuộc đơn vị nào."
                  >
                    <Select
                      allowClear
                      disabled={isHq}
                      placeholder={isHq ? '-- Không áp dụng cho Trụ sở chính --' : '-- Không có (Đơn vị cấp cao nhất) --'}
                    >
                      <Select.Option value={null}>-- Không có (Đơn vị cấp cao nhất) --</Select.Option>
                      {getAvailableParents().map((b) => (
                        <Select.Option key={b.id} value={b.id}>
                          {b.branchName} {b.isHeadquarters ? '(Trụ sở chính)' : ''}
                        </Select.Option>
                      ))}
                    </Select>
                  </Form.Item>
                );
              }}
            </Form.Item>

            <div className="flex items-center gap-6 mt-1">
              <Form.Item
                name="isHeadquarters"
                label="Thiết lập là Trụ sở chính của tổ chức"
                valuePropName="checked"
                className="mb-0"
              >
                <Switch />
              </Form.Item>

              <Form.Item
                name="status"
                label="Trạng thái hoạt động"
                initialValue="ACTIVE"
                className="mb-0"
              >
                <Select style={{ width: 160 }}>
                  <Select.Option value="ACTIVE">Đang hoạt động</Select.Option>
                  <Select.Option value="INACTIVE">Tạm ngừng</Select.Option>
                </Select>
              </Form.Item>
            </div>
          </div>

          {/* Section 2: Tìm kiếm địa điểm qua API OpenStreetMap & GPS */}
          <div className="bg-indigo-50/50 p-4 rounded-xl border border-indigo-100">
            <div className="flex items-center justify-between mb-2">
              <h4 className="text-xs font-bold text-indigo-900 uppercase tracking-wider flex items-center gap-1.5">
                <Compass size={15} className="text-indigo-600" />
                <span>2. Thiết lập Vị trí Địa lý & Hàng rào Điểm danh (Geofence)</span>
              </h4>
              <button
                type="button"
                onClick={handleGetCurrentLocation}
                className="inline-flex items-center gap-1 px-3 py-1 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-medium shadow-xs transition"
              >
                <Navigation size={13} />
                <span>Xác định vị trí hiện tại (GPS)</span>
              </button>
            </div>

            {/* Ô tìm kiếm địa điểm Nominatim API bên thứ 3 */}
            <div className="relative mb-3">
              <div className="relative">
                <input
                  type="text"
                  value={locationSearchText}
                  onChange={(e) => handleSearchLocation(e.target.value)}
                  placeholder="Nhập tên địa danh, tòa nhà hoặc địa chỉ để tìm kiếm vị trí (Ví dụ: Học viện Công nghệ Bưu chính Viễn thông, Tòa nhà FPT...)"
                  className="w-full pl-9 pr-9 py-2 bg-white border border-indigo-200 rounded-lg text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500 shadow-xs"
                />
                <div className="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none text-slate-400">
                  <Search size={15} />
                </div>
                {searchingLocation && (
                  <div className="absolute inset-y-0 right-0 pr-3 flex items-center">
                    <Loader2 size={15} className="animate-spin text-indigo-600" />
                  </div>
                )}
              </div>

              {/* Dropdown danh sách kết quả từ Nominatim */}
              {showLocationDropdown && (
                <div className="absolute z-50 left-0 right-0 mt-1 bg-white border border-slate-200 rounded-xl shadow-lg max-h-56 overflow-y-auto divide-y divide-slate-100 text-xs">
                  {locationResults.length === 0 ? (
                    <div className="p-3 text-slate-400 text-center">
                      Không tìm thấy địa điểm phù hợp trong cơ sở dữ liệu bản đồ.
                    </div>
                  ) : (
                    locationResults.map((item, idx) => (
                      <div
                        key={idx}
                        onClick={() => handleSelectLocationResult(item)}
                        className="p-2.5 hover:bg-indigo-50 cursor-pointer flex items-start gap-2 transition"
                      >
                        <MapPin size={15} className="text-rose-500 flex-shrink-0 mt-0.5" />
                        <div>
                          <div className="font-semibold text-slate-800">
                            {item.name || item.display_name?.split(',')[0]}
                          </div>
                          <div className="text-[11px] text-slate-500 leading-tight">
                            {item.display_name}
                          </div>
                        </div>
                      </div>
                    ))
                  )}
                </div>
              )}
            </div>

            <Form.Item
              name="address"
              label="Địa chỉ thực tế của chi nhánh"
              rules={[{ required: true, message: 'Vui lòng nhập địa chỉ chi nhánh!' }]}
            >
              <Input placeholder="Số nhà, tên đường, phường/xã, quận/huyện, tỉnh/thành phố" />
            </Form.Item>

            {/* Tọa độ kỹ thuật giữ trong form state để gửi API, không bắt người dùng nhập tay.
                Người dùng chọn vị trí bằng ô tìm kiếm địa chỉ, nút GPS hoặc thao tác trên bản đồ. */}
            <Form.Item name="latitude" hidden rules={[{ required: true, message: 'Vui lòng chọn vị trí trên bản đồ!' }]}>
              <InputNumber />
            </Form.Item>
            <Form.Item name="longitude" hidden rules={[{ required: true, message: 'Vui lòng chọn vị trí trên bản đồ!' }]}>
              <InputNumber />
            </Form.Item>

            <Form.Item noStyle shouldUpdate={(prev, cur) => prev.address !== cur.address}>
              {({ getFieldValue }) => {
                const addr = getFieldValue('address');
                return (
            <div className="rounded-lg border border-indigo-200 bg-white px-3 py-2.5 text-xs shadow-xs">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-1.5 font-semibold text-slate-800">
                  <MapPin size={14} className="text-rose-500" />
                  <span>Vị trí đã chọn</span>
                </div>
                <span className="rounded-full bg-emerald-50 px-2 py-0.5 text-[11px] font-medium text-emerald-700 border border-emerald-200">
                  Đã tự động điền từ bản đồ / địa chỉ
                </span>
              </div>
              <p className="mt-1.5 font-medium text-slate-800" title={addr || ''}>
                {addr || 'Chưa có địa chỉ — hãy tìm địa chỉ ở trên hoặc chạm vào bản đồ.'}
              </p>
              <p className="mt-1 text-[11px] text-slate-500">
                Vị trí này sẽ được dùng để kiểm tra nhân viên đang ở trong phạm vi chi nhánh khi chấm công.
              </p>
              <p className="mt-1 text-[11px] text-slate-400">
                Có thể đổi vị trí bằng cách tìm địa chỉ, dùng GPS hoặc nhấp/kéo ghim trên bản đồ.
              </p>
            </div>
                );
              }}
            </Form.Item>

            {/* Trực quan hóa bản đồ Leaflet tương tác */}
            {currentLat && currentLng && (
              <div className="mt-2 rounded-xl overflow-hidden border border-indigo-200 bg-white shadow-xs">
                <div className="p-2 bg-slate-50 border-b border-slate-200 flex items-center justify-between text-[11px] text-slate-600 font-medium">
                  <div className="flex items-center gap-1.5">
                    <MapPin size={13} className="text-rose-500" />
                    <span>Bản đồ kiểm soát vị trí & Phạm vi Geofence (Bán kính: <strong className="text-indigo-600">{currentRadius}m</strong>)</span>
                  </div>
                  <a
                    href={`https://www.google.com/maps?q=${currentLat},${currentLng}`}
                    target="_blank"
                    rel="noreferrer"
                    className="text-indigo-600 hover:underline flex items-center gap-1 font-medium"
                  >
                    <span>Xem vị trí trên Google Maps</span>
                    <ExternalLink size={11} />
                  </a>
                </div>
                <BranchMapPicker
                  lat={currentLat}
                  lng={currentLng}
                  radius={currentRadius}
                  onLocationChange={handleMapLocationChange}
                />
              </div>
            )}
          </div>

          {/* Section 3: Quy tắc Geofencing & Xác thực mạng */}
          <div className="bg-slate-50 p-4 rounded-xl border border-slate-200">
            <h4 className="text-xs font-bold text-slate-700 uppercase tracking-wider mb-3">
              3. CHÍNH SÁCH KIỂM SOÁT ĐIỂM DANH & HẠ TẦNG MẠNG
            </h4>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              <Form.Item
                name="radiusMeters"
                label="Bán kính cho phép chấm công (mét)"
                tooltip="Vòng tròn trên bản đồ. Nhân viên đứng trong vòng này thì được tính là có mặt tại chi nhánh."
                extra="Ví dụ: 100m cho văn phòng nhỏ, 200–300m cho khuôn viên rộng."
                rules={[{ required: true, message: 'Vui lòng nhập bán kính!' }]}
              >
                <InputNumber min={10} max={2000} className="w-full" />
              </Form.Item>

              <Form.Item
                name="maxAllowedAccuracy"
                label="Sai số định vị tối đa cho phép (mét)"
                tooltip="Điện thoại báo sai số định vị càng nhỏ càng chính xác. Nếu sai số vượt ngưỡng này, lượt chấm công sẽ bị từ chối để chống gian lận vị trí."
                extra="Giữ mặc định 150m nếu bạn không chắc."
                rules={[{ required: true, message: 'Vui lòng nhập ngưỡng sai số!' }]}
              >
                <InputNumber min={20} max={500} className="w-full" />
              </Form.Item>

              <Form.Item
                name="verificationMode"
                label="Cách xác nhận nhân viên có mặt"
                tooltip="Chọn GPS để kiểm tra vị trí điện thoại, địa chỉ IP/Wi-Fi để kiểm tra mạng công ty, hoặc kết hợp cả hai."
                rules={[{ required: true }]}
              >
                <Select>
                  <Select.Option value="GPS_OR_IP">GPS hoặc địa chỉ IP</Select.Option>
                  <Select.Option value="GPS_ONLY">GPS</Select.Option>
                  <Select.Option value="IP_ONLY">Địa chỉ IP</Select.Option>
                  <Select.Option value="GPS_AND_IP">GPS và địa chỉ IP</Select.Option>
                </Select>
              </Form.Item>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              <Form.Item
                name="allowedIpRanges"
                label="Dải địa chỉ IP công ty (nếu chấm công bằng mạng)"
                tooltip="Chỉ cần nhập khi chọn cách xác nhận có dùng địa chỉ IP. Nhiều dải cách nhau bằng dấu phẩy."
                extra="Ví dụ: 192.168.1.0/24, 14.232.208.55"
              >
                <Input placeholder="Ví dụ: 192.168.1.0/24, 14.232.208.55" prefix={<Network size={14} className="text-slate-400" />} />
              </Form.Item>

              <Form.Item
                name="wifiSsid"
                label="Tên Wi-Fi công ty (nếu có)"
                tooltip="Tên mạng Wi-Fi tại chi nhánh, dùng để nhận biết nhân viên đang ở công ty."
              >
                <Input placeholder="Ví dụ: CongTy_Office_5G" prefix={<Wifi size={14} className="text-slate-400" />} />
              </Form.Item>
            </div>

            <details className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs">
              <summary className="cursor-pointer font-semibold text-slate-600 hover:text-indigo-600">
                Cài đặt nâng cao (kỹ thuật, giữ nguyên nếu không chắc)
              </summary>
              <div className="mt-2 max-w-xs">
                <Form.Item
                  name="accuracyToleranceMeters"
                  label="Dung sai kỹ thuật cho sai số định vị (mét)"
                  tooltip="Dung sai cho phép sai số định vị GPS (mặc định 50 mét)."
                  extra="Chỉ điều chỉnh khi thiết bị định vị tại khu vực này có sai số GPS lớn."
                  className="mb-1"
                >
                  <InputNumber min={10} max={500} className="w-full" />
                </Form.Item>
              </div>
            </details>
          </div>

          {/* Form Actions */}
          <div className="flex justify-end gap-2 pt-3 border-t border-slate-100">
            <button
              type="button"
              onClick={() => setModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50 transition"
            >
              Hủy bỏ
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-5 py-2 bg-indigo-600 hover:bg-indigo-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50 transition flex items-center gap-1.5"
            >
              {submitting && <Loader2 size={14} className="animate-spin" />}
              <span>{submitting ? 'Đang lưu dữ liệu...' : editingBranch ? 'Lưu thông tin chi nhánh' : 'Tạo mới chi nhánh'}</span>
            </button>
          </div>
        </Form>
      </Modal>

      {/* Modal Xem Danh Sách Phòng Ban Của Chi Nhánh */}
      <Modal
        title={
          <div className="flex items-center gap-2 text-slate-800 font-bold text-base">
            <Users2 className="text-indigo-600" size={20} />
            <span>Cơ Cấu Phòng Ban Trực Thuộc — {activeBranchName}</span>
          </div>
        }
        open={deptModalOpen}
        onCancel={() => setDeptModalOpen(false)}
        footer={null}
        width={680}
      >
        <div className="py-2">
          {loadingDepts ? (
            <div className="py-8 text-center text-slate-400 text-xs">
              <Loader2 className="animate-spin inline-block mr-2" size={16} />
              Hệ thống đang tải danh sách phòng ban...
            </div>
          ) : selectedBranchDepts.length === 0 ? (
            <div className="py-8 text-center text-slate-400 text-xs">
              Chi nhánh hiện tại chưa có phòng ban trực thuộc được cấu hình.
            </div>
          ) : (
            <div className="overflow-x-auto w-full max-w-full">
              <table className="w-full min-w-[550px] text-left text-xs">
                <thead>
                  <tr className="bg-slate-50 border-b border-slate-200 text-slate-500 uppercase font-semibold">
                    <th className="py-2.5 px-3">Tên phòng ban</th>
                    <th className="py-2.5 px-3">Trưởng phòng ban</th>
                    <th className="py-2.5 px-3 text-center">Số lượng nhân sự</th>
                    <th className="py-2.5 px-3 text-center">Trạng thái hoạt động</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {selectedBranchDepts.map((d) => (
                    <tr key={d.id} className="hover:bg-slate-50">
                      <td className="py-2.5 px-3 font-semibold text-slate-800">
                        {d.departmentName}
                      </td>
                      <td className="py-2.5 px-3 text-slate-600">
                        {d.managerName ? (
                          <span>{d.managerName}</span>
                        ) : (
                          <span className="text-slate-400 italic">Chưa bổ nhiệm</span>
                        )}
                      </td>
                      <td className="py-2.5 px-3 text-center font-bold text-indigo-600">
                        {d.memberCount || 0}
                      </td>
                      <td className="py-2.5 px-3 text-center">
                        <Tag color={d.status === 'ACTIVE' ? 'success' : 'default'}>
                          {d.status === 'ACTIVE' ? 'Đang hoạt động' : 'Tạm ngừng'}
                        </Tag>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </Modal>
    </div>
  );
};

export default ManageBranches;
