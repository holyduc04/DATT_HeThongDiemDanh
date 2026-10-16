# THROWAWAY SPIKE ONLY: starts a disposable mysql:8.0 container without ports/volumes.
# Expected negative MySQL cases write stderr; capture them instead of PowerShell 5 treating them as terminating.
$ErrorActionPreference = 'Continue'
if (Get-Variable -Name PSNativeCommandUseErrorActionPreference -ErrorAction SilentlyContinue) {
    $PSNativeCommandUseErrorActionPreference = $false
}
$containerName = 'attendance-mysql-spike-' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$scratchPassword = 'spike-' + [guid]::NewGuid().ToString('N')
$containerId = $null
$failed = 0
$passed = 0

function Invoke-SpikeSql {
    param([string]$Sql)
    $result = & docker exec -e "MYSQL_PWD=$scratchPassword" $containerName mysql -uroot -D attendance_invariant_spike -Nse $Sql 2>&1 | Out-String
    return @{ Code = $LASTEXITCODE; Output = $result.Trim() }
}

try {
    $containerId = (& docker run --rm -d --name $containerName -e "MYSQL_ROOT_PASSWORD=$scratchPassword" mysql:8.0 2>&1 | Out-String).Trim()
    if ($LASTEXITCODE -ne 0 -or -not $containerId) { throw "Cannot start disposable mysql:8.0 container: $containerId" }

    $ready = $false
    for ($attempt = 0; $attempt -lt 45; $attempt++) {
        $ping = & docker exec -e "MYSQL_PWD=$scratchPassword" $containerName mysqladmin -uroot ping 2>&1 | Out-String
        if ($LASTEXITCODE -eq 0 -and $ping -match 'mysqld is alive') { $ready = $true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $ready) { throw 'MySQL did not become ready within 90 seconds.' }

    $schema = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'schema.sql') -Encoding UTF8 -Raw
    $schemaResult = $schema | docker exec -i -e "MYSQL_PWD=$scratchPassword" $containerName mysql -uroot 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0) { throw "Scratch DDL rejected: $schemaResult" }

    $version = Invoke-SpikeSql 'SELECT VERSION()'
    Write-Output "SERVER_VERSION=$($version.Output)"

    $cases = @(
        @{ Name='valid original item'; Sql="INSERT INTO disbursement_items (tenant_id,id,order_id,obligation_id,revision_id,amount,currency,membership_id,obligation_bank_ref,beneficiary_bank_revision_id,status) VALUES (1,801,601,501,401,1000,'VND',10,101,101,'DRAFT')"; Reject=$false },
        @{ Name='wrong original account'; Sql="INSERT INTO disbursement_items (tenant_id,id,order_id,obligation_id,revision_id,amount,currency,membership_id,obligation_bank_ref,beneficiary_bank_revision_id,status) VALUES (1,802,601,501,401,1000,'VND',10,101,102,'FAILED')"; Reject=$true; Pattern='ck_item_original_bank' },
        @{ Name='cross-member beneficiary account'; Sql="INSERT INTO disbursement_items (tenant_id,id,order_id,obligation_id,revision_id,amount,currency,membership_id,obligation_bank_ref,beneficiary_bank_revision_id,status,replaces_item_id,approval_subject_id) VALUES (1,803,601,501,401,1000,'VND',10,101,201,'FAILED',801,900)"; Reject=$true; Pattern='fk_item_bank' },
        @{ Name='wrong obligation amount'; Sql="INSERT INTO disbursement_items (tenant_id,id,order_id,obligation_id,revision_id,amount,currency,membership_id,obligation_bank_ref,beneficiary_bank_revision_id,status) VALUES (1,804,601,501,401,999,'VND',10,101,101,'FAILED')"; Reject=$true; Pattern='fk_item_obligation' },
        @{ Name='duplicate active hold'; Sql="INSERT INTO disbursement_items (tenant_id,id,order_id,obligation_id,revision_id,amount,currency,membership_id,obligation_bank_ref,beneficiary_bank_revision_id,status) VALUES (1,805,601,501,401,1000,'VND',10,101,101,'DRAFT')"; Reject=$true; Pattern='uq_item_hold' },
        @{ Name='creator cannot sign'; Sql="UPDATE disbursement_orders SET signed_by_membership_id=11 WHERE tenant_id=1 AND id=601"; Reject=$true; Pattern='ck_order_separate_signer' },
        @{ Name='stored generated FK valid participant'; Sql="INSERT INTO approval_participants VALUES (1,901,701,'SELF_EXCLUDED',10,11,12,'REVIEW')"; Reject=$false },
        @{ Name='owner cannot review'; Sql="INSERT INTO approval_participants VALUES (1,902,701,'SELF_EXCLUDED',10,11,10,'REVIEW')"; Reject=$true; Pattern='ck_participant_owner' },
        @{ Name='beneficiary cannot review'; Sql="INSERT INTO approval_participants VALUES (1,903,701,'SELF_EXCLUDED',10,11,11,'REVIEW')"; Reject=$true; Pattern='ck_participant_owner' },
        @{ Name='wrong copied generated guard'; Sql="INSERT INTO approval_participants VALUES (1,904,701,'SELF_EXCLUDED',10,10,13,'REVIEW')"; Reject=$true; Pattern='fk_participant_revision' },
        @{ Name='stage and duty mismatch'; Sql="INSERT INTO approval_stage_assignments (tenant_id,id,participant_id,revision_id,sod_profile,duty_group,stage) VALUES (1,905,901,701,'SELF_EXCLUDED','REVIEW','MAKER')"; Reject=$true; Pattern='ck_stage_group' },
        @{ Name='pending invitation'; Sql="INSERT INTO membership_invitations (tenant_id,id,normalized_email,token_hash,status) VALUES (1,1001,'sample@example.invalid',REPEAT('a',64),'PENDING')"; Reject=$false },
        @{ Name='duplicate pending invitation'; Sql="INSERT INTO membership_invitations (tenant_id,id,normalized_email,token_hash,status) VALUES (1,1002,'sample@example.invalid',REPEAT('b',64),'PENDING')"; Reject=$true; Pattern='uq_invite_pending' },
        @{ Name='duplicate invitation token'; Sql="INSERT INTO membership_invitations (tenant_id,id,normalized_email,token_hash,status) VALUES (1,1003,'other@example.invalid',REPEAT('a',64),'PENDING')"; Reject=$true; Pattern='uq_invite_token' },
        @{ Name='first leave use'; Sql="INSERT INTO leave_balance_entries (tenant_id,id,leave_type_id,entry_kind,leave_request_id) VALUES (1,1101,1,'USE',501)"; Reject=$false },
        @{ Name='leave reversal entry'; Sql="INSERT INTO leave_balance_entries (tenant_id,id,leave_type_id,entry_kind,leave_request_id) VALUES (1,1102,1,'REVERSAL',501)"; Reject=$false },
        @{ Name='same leave request cannot be reused'; Sql="INSERT INTO leave_balance_entries (tenant_id,id,leave_type_id,entry_kind,leave_request_id) VALUES (1,1103,1,'USE',501)"; Reject=$true; Pattern='uq_leave_use' },
        @{ Name='leave use requires request'; Sql="INSERT INTO leave_balance_entries (tenant_id,id,leave_type_id,entry_kind) VALUES (1,1104,1,'USE')"; Reject=$true; Pattern='ck_leave_use_request' },
        @{ Name='release hold before replacement'; Sql="UPDATE disbursement_items SET status='CANCELLED_BEFORE_SEND' WHERE tenant_id=1 AND id=801"; Reject=$false },
        @{ Name='replacement needs approval'; Sql="INSERT INTO disbursement_items (tenant_id,id,order_id,obligation_id,revision_id,amount,currency,membership_id,obligation_bank_ref,beneficiary_bank_revision_id,status,replaces_item_id) VALUES (1,806,601,501,401,1000,'VND',10,101,102,'FAILED',801)"; Reject=$true; Pattern='ck_item_replacement_approval' },
        @{ Name='valid same-member replacement'; Sql="INSERT INTO disbursement_items (tenant_id,id,order_id,obligation_id,revision_id,amount,currency,membership_id,obligation_bank_ref,beneficiary_bank_revision_id,status,replaces_item_id,approval_subject_id) VALUES (1,807,601,501,401,1000,'VND',10,101,102,'DRAFT',801,900)"; Reject=$false },
        @{ Name='replacement cannot use another member account'; Sql="INSERT INTO disbursement_items (tenant_id,id,order_id,obligation_id,revision_id,amount,currency,membership_id,obligation_bank_ref,beneficiary_bank_revision_id,status,replaces_item_id,approval_subject_id) VALUES (1,808,601,501,401,1000,'VND',10,101,201,'FAILED',801,900)"; Reject=$true; Pattern='fk_item_bank' },
        @{ Name='nullable FK column rejected'; Sql="INSERT INTO disbursement_items (tenant_id,id,order_id,obligation_id,revision_id,amount,currency,membership_id,obligation_bank_ref,beneficiary_bank_revision_id,status) VALUES (1,809,601,501,401,1000,'VND',10,NULL,101,'FAILED')"; Reject=$true; Pattern='cannot be null' }
    )

    foreach ($case in $cases) {
        $result = Invoke-SpikeSql $case.Sql
        $isExpected = if ($case.Reject) { $result.Code -ne 0 -and $result.Output -match $case.Pattern } else { $result.Code -eq 0 }
        if ($isExpected) { $passed++; Write-Output "PASS $($case.Name)" }
        else { $failed++; Write-Output "FAIL $($case.Name): exit=$($result.Code) output=$($result.Output)" }
    }
    Write-Output "RESULT passed=$passed failed=$failed"
    if ($failed -gt 0) { exit 1 }
}
finally {
    if ($containerId) {
        & docker stop $containerId | Out-Null
        Write-Output "DISPOSED disposable container $containerName (no volume/port)"
    }
}
