package com.yilin.elderlycare.module.elder.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.elder.entity.FamilyRelation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 老人与家属关系绑定 Mapper
 */
@Mapper
public interface FamilyRelationMapper extends BaseMapper<FamilyRelation> {

    /**
     * 审核通过且设为第一联系人时，将该老人其余绑定记录的第一联系人标志清零，保证第一联系人唯一
     */
    @Update("""
            UPDATE family_relation
            SET is_primary = 0,
                update_time = NOW()
            WHERE elder_id = #{elderId}
              AND id <> #{excludeId}
              AND deleted = 0
              AND is_primary = 1
            """)
    int clearOtherPrimaryByElderId(@Param("elderId") Long elderId,
                                   @Param("excludeId") Long excludeId);

    /**
     * 查询(老人, 家属)是否曾存在已被逻辑删除的历史记录（用于解绑后重新申请时复激活，避免触发 uk_elder_family 唯一键冲突）
     */
    @Select("""
            SELECT id
            FROM family_relation
            WHERE elder_id = #{elderId}
              AND family_user_id = #{familyUserId}
              AND deleted = 1
            LIMIT 1
            """)
    Long selectDeletedIdByElderAndFamily(@Param("elderId") Long elderId,
                                         @Param("familyUserId") Long familyUserId);

    /**
     * 复激活曾解除绑定的历史记录并重置为待审核状态
     */
    @Update("""
            UPDATE family_relation
            SET deleted = 0,
                relation_type = #{relationType},
                is_primary = #{isPrimary},
                bind_status = 'PENDING',
                reviewer_id = NULL,
                review_remark = NULL,
                create_time = NOW(),
                update_time = NOW()
            WHERE id = #{id}
              AND deleted = 1
            """)
    int reactivateDeletedRelation(@Param("id") Long id,
                                  @Param("relationType") String relationType,
                                  @Param("isPrimary") Integer isPrimary);

    /**
     * 驳回后允许家属重新发起申请：原位重置为待审核状态
     */
    @Update("""
            UPDATE family_relation
            SET relation_type = #{relationType},
                is_primary = #{isPrimary},
                bind_status = 'PENDING',
                reviewer_id = NULL,
                review_remark = NULL,
                update_time = NOW()
            WHERE id = #{id}
              AND bind_status = 'REJECTED'
              AND deleted = 0
            """)
    int reapplyRejectedRelation(@Param("id") Long id,
                                @Param("relationType") String relationType,
                                @Param("isPrimary") Integer isPrimary);

    /**
     * 原子条件审核家属绑定申请（防止并发审核互相覆盖）
     */
    @Update("""
            UPDATE family_relation
            SET bind_status = #{bindStatus},
                reviewer_id = #{reviewerId},
                review_remark = #{reviewRemark},
                update_time = NOW()
            WHERE id = #{id}
              AND bind_status = 'PENDING'
              AND deleted = 0
            """)
    int reviewBindingAtomically(@Param("id") Long id,
                                @Param("bindStatus") String bindStatus,
                                @Param("reviewerId") Long reviewerId,
                                @Param("reviewRemark") String reviewRemark);
}
