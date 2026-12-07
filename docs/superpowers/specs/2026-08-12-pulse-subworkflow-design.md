# Pulse sub-workflow 子流程编排设计

> 日期：2026-08-12
> 状态：已批准（用户 2026-08-12 确认）
> 范围：单元 C —— sub-workflow 节点（父子实例编排）

## 背景

AUDIT 标记 sub-workflow（🧱 占位）只记 `sub_workflow_key`，不创建子实例、不挂起父流程。本设计实现 S5：父流程执行到 sub-workflow 节点时创建子实例、挂起父、子完成后 resume 父并合并输出。

## 1. 父子关联（context JSONB，不改 Strapi schema）

- 子实例 context：`parent_instance_id` = 父实例 documentId。
- 父实例 context：`waiting_for_child_instance` = 子实例 documentId（挂起时写入）。

## 2. NodeResult 加 `subWorkflowKey`

`NodeResult.subWorkflowKey: String? = null`。`SubWorkflowHandler` 从 `success` 改为 `suspend + subWorkflowKey`。

## 3. SubWorkflowCoordinator（executor @Singleton）

- `triggerSubWorkflow(parentId, parentNodeId, childKey, parentContext)`：
  1. `definitionRepository.findByKey(childKey)` 找子流程
  2. `instanceRepository.createInstance(childDef, context=parentContext + workflow_document_id=child + parent_instance_id)`
  3. 父：`updateContext(waiting_for_child_instance)` + `updateCurrentNodes([parentNodeId])` + `updateStatus(SUSPENDED)`
  4. `rabbitMQPublisher.sendInstanceStart(childId)`
- `onChildCompleted(childId)`：查子实例 → 若有 `parent_instance_id`，发 `instance.resume` 给父，input = `{ sub_workflow_output: 子context, sub_workflow_status: completed|failed, sub_workflow_error? }`。

## 4. 接线

- executor `RabbitMQPublisher` 加 `sendInstanceResume`。
- executor `DefinitionRepository` 补 `findByKey` + 读 `key` 列（现在写死 `key=""`）。
- executor `InstanceRepository` 加 `createInstance`。
- `EngineStepResult.Suspended` 透传 `subWorkflowKey`；processStep：Suspended 且 `subWorkflowKey != null` → `triggerSubWorkflow`；COMPLETED/FAILED → `onChildCompleted`。

## 5. 关键决策

- 顺序：**先挂起父 → 再起子**，避免「子秒完成、父未挂起」导致 resume 被 SUSPENDED 守卫丢弃。
- 父恢复复用 `handleInstanceResume`（父 SUSPENDED，守卫通过；子输出以 `sub_workflow_output` 嵌套合并，避免子 context 的 `workflow_document_id` 覆盖父的）。
- 子失败：父仍 resume，带 `sub_workflow_status=failed` + `sub_workflow_error` 标记，由父后续节点（如 condition）决定，父不直接 FAILED。

## 测试边界

coordinator / processStep 钩子依赖 DB + broker，无 MockK 无法单测。可单测：`SubWorkflowHandler`（suspend + subWorkflowKey）、NodeResult 字段。

## 决策记录

1. 父子关联用 context JSONB，不加 `parent_instance_id` 列。
2. 子输出以 `sub_workflow_output` 嵌套传递，避免覆盖父结构键。
3. 子失败 → 父 resume 带标记，父后续节点决定。
