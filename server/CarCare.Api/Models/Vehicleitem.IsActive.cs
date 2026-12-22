namespace CarCare.Api.Models;

/// <summary>
/// "관리 안 함" 설정 (VehicleItem.IsActive 컬럼, CarCare_DB_Update_01.sql 에서 추가).
/// scaffold로 만든 Vehicleitem.cs 와 같은 클래스(partial)라서 Vehicleitem.cs 는 그대로 둔다.
/// ※ 나중에 DB를 다시 scaffold하면 Vehicleitem.cs 에도 IsActive가 생기므로 이 파일을 지운다.
/// </summary>
public partial class Vehicleitem
{
    /// <summary>false면 사용자가 "관리 안 함"으로 숨긴 소모품 (상태·알림에서 빠진다)</summary>
    public bool IsActive { get; set; } = true;
}
