package com.attendance.service;

import com.attendance.dto.BranchRequestDTO;
import com.attendance.dto.BranchResponseDTO;
import com.attendance.model.Branch;
import com.attendance.model.AccountStatus;
import com.attendance.model.User;
import com.attendance.repository.BranchRepository;
import com.attendance.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BranchService {

    private final BranchRepository branchRepository;
    private final UserRepository userRepository;
    private final AuthenticatedUserService authenticatedUserService;

    private Long getCurrentTenantId() {
        User user = authenticatedUserService.getCurrentUser();
        if (user == null || user.getTenantId() == null) {
            throw new IllegalStateException("Tài khoản chưa được gắn tenant");
        }
        return user.getTenantId();
    }

    public List<BranchResponseDTO> getAllBranches() {
        Long tenantId = getCurrentTenantId();
        return branchRepository.findByTenantId(tenantId).stream()
                .map(BranchResponseDTO::fromEntity)
                .collect(Collectors.toList());
    }

    public List<BranchResponseDTO> getActiveBranches() {
        Long tenantId = getCurrentTenantId();
        return branchRepository.findByTenantIdAndStatus(tenantId, AccountStatus.ACTIVE.value()).stream()
                .map(BranchResponseDTO::fromEntity)
                .collect(Collectors.toList());
    }

    public BranchResponseDTO getBranchById(Long id) {
        Branch branch = getBranchEntityById(id);
        return BranchResponseDTO.fromEntity(branch);
    }

    public Branch getBranchEntityById(Long id) {
        Long tenantId = getCurrentTenantId();
        return branchRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy chi nhánh với ID: " + id));
    }

    @Transactional
    public BranchResponseDTO createBranch(BranchRequestDTO request) {
        Long tenantId = getCurrentTenantId();
        if (request.getBranchCode() != null && branchRepository.existsByTenantIdAndBranchCode(tenantId, request.getBranchCode().trim())) {
            throw new RuntimeException("Mã chi nhánh đã tồn tại: " + request.getBranchCode());
        }

        User manager = null;
        if (request.getManagerId() != null) {
            manager = userRepository.findById(request.getManagerId())
                    .filter(m -> Objects.equals(m.getTenantId(), tenantId))
                    .orElse(null);
        }

        Branch parent = null;
        if (request.getParentId() != null) {
            parent = getBranchEntityById(request.getParentId());
        }

        Branch branch = Branch.builder()
                .tenantId(tenantId)
                .branchCode(request.getBranchCode() != null ? request.getBranchCode().trim() : null)
                .branchName(request.getBranchName() != null ? request.getBranchName().trim() : null)
                .address(request.getAddress())
                .latitude(request.getLatitude())
                .longitude(request.getLongitude())
                .radiusMeters(request.getRadiusMeters() != null ? request.getRadiusMeters() : 100.0)
                .accuracyToleranceMeters(request.getAccuracyToleranceMeters() != null ? request.getAccuracyToleranceMeters() : 50.0)
                .maxAllowedAccuracy(request.getMaxAllowedAccuracy() != null ? request.getMaxAllowedAccuracy() : 150.0)
                .allowedIpRanges(request.getAllowedIpRanges())
                .wifiSsid(request.getWifiSsid())
                .verificationMode(request.getVerificationMode() != null ? request.getVerificationMode() : "GPS_OR_IP")
                .manager(manager)
                .parent(parent)
                .isHeadquarters(request.getIsHeadquarters() != null ? request.getIsHeadquarters() : false)
                .status(request.getStatus() != null ? AccountStatus.fromValue(request.getStatus()).value() : AccountStatus.ACTIVE.value())
                .build();

        Branch saved = branchRepository.save(branch);
        return BranchResponseDTO.fromEntity(saved);
    }

    @Transactional
    public BranchResponseDTO updateBranch(Long id, BranchRequestDTO request) {
        Branch branch = getBranchEntityById(id);
        Long tenantId = getCurrentTenantId();

        if (request.getBranchName() != null) branch.setBranchName(request.getBranchName().trim());
        if (request.getAddress() != null) branch.setAddress(request.getAddress());
        if (request.getLatitude() != null) branch.setLatitude(request.getLatitude());
        if (request.getLongitude() != null) branch.setLongitude(request.getLongitude());
        if (request.getRadiusMeters() != null) branch.setRadiusMeters(request.getRadiusMeters());
        if (request.getAccuracyToleranceMeters() != null) branch.setAccuracyToleranceMeters(request.getAccuracyToleranceMeters());
        if (request.getMaxAllowedAccuracy() != null) branch.setMaxAllowedAccuracy(request.getMaxAllowedAccuracy());
        if (request.getAllowedIpRanges() != null) branch.setAllowedIpRanges(request.getAllowedIpRanges());
        if (request.getWifiSsid() != null) branch.setWifiSsid(request.getWifiSsid());
        if (request.getVerificationMode() != null) branch.setVerificationMode(request.getVerificationMode());
        if (request.getIsHeadquarters() != null) branch.setIsHeadquarters(request.getIsHeadquarters());
        if (request.getStatus() != null) branch.setStatus(AccountStatus.fromValue(request.getStatus()).value());

        if (request.getManagerId() != null) {
            User manager = userRepository.findById(request.getManagerId())
                    .filter(m -> Objects.equals(m.getTenantId(), tenantId))
                    .orElse(null);
            branch.setManager(manager);
        }

        if (request.getParentId() != null) {
            if (request.getParentId().equals(id)) {
                throw new RuntimeException("Một chi nhánh không thể làm đơn vị cấp trên của chính mình!");
            }
            Branch potentialParent = getBranchEntityById(request.getParentId());
            // Kiểm tra vòng lặp phân cấp cây tổ chức
            Branch temp = potentialParent;
            while (temp != null) {
                if (temp.getId().equals(id)) {
                    throw new RuntimeException("Phát hiện vòng lặp phân cấp! Đơn vị được chọn đang là đơn vị trực thuộc của chi nhánh này.");
                }
                temp = temp.getParent();
            }
            branch.setParent(potentialParent);
        } else if (Boolean.TRUE.equals(request.getIsHeadquarters())) {
            branch.setParent(null);
        }

        Branch updated = branchRepository.save(branch);
        return BranchResponseDTO.fromEntity(updated);
    }

    public List<BranchResponseDTO> getBranchTree() {
        Long tenantId = getCurrentTenantId();
        List<Branch> allBranches = branchRepository.findByTenantId(tenantId);
        Map<Long, BranchResponseDTO> dtoMap = new HashMap<>();
        for (Branch b : allBranches) {
            BranchResponseDTO dto = BranchResponseDTO.fromEntity(b);
            dto.setChildren(new ArrayList<>());
            dtoMap.put(b.getId(), dto);
        }

        List<BranchResponseDTO> roots = new ArrayList<>();
        for (Branch b : allBranches) {
            BranchResponseDTO dto = dtoMap.get(b.getId());
            if (b.getParent() != null && dtoMap.containsKey(b.getParent().getId())) {
                dtoMap.get(b.getParent().getId()).getChildren().add(dto);
            } else {
                roots.add(dto);
            }
        }
        return roots;
    }

    @Transactional
    public void deleteBranch(Long id) {
        Branch branch = getBranchEntityById(id);
        branch.setStatus(AccountStatus.INACTIVE.value());
        branchRepository.save(branch);
    }

    public double calculateDistance(double lat1, double lon1, double lat2, double lon2) {
        final int R = 6371000; // mét
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c;
    }

    public boolean isIpAllowed(String clientIp, String allowedRanges) {
        if (clientIp == null || allowedRanges == null || allowedRanges.trim().isEmpty()) {
            return false;
        }

        String[] ranges = allowedRanges.split(",");
        for (String range : ranges) {
            String target = range.trim();
            if (target.equalsIgnoreCase(clientIp.trim())) {
                return true;
            }
            if (target.contains("/")) {
                if (isIpInCidr(clientIp.trim(), target)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isIpInCidr(String ip, String cidr) {
        try {
            String[] parts = cidr.split("/");
            String networkIp = parts[0];
            int prefixLength = Integer.parseInt(parts[1]);

            byte[] ipBytes = InetAddress.getByName(ip).getAddress();
            byte[] netBytes = InetAddress.getByName(networkIp).getAddress();

            if (ipBytes.length != netBytes.length) {
                return false;
            }

            int fullBytes = prefixLength / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (ipBytes[i] != netBytes[i]) {
                    return false;
                }
            }

            int remainingBits = prefixLength % 8;
            if (remainingBits > 0 && fullBytes < ipBytes.length) {
                int mask = (0xFF << (8 - remainingBits)) & 0xFF;
                if ((ipBytes[fullBytes] & mask) != (netBytes[fullBytes] & mask)) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
