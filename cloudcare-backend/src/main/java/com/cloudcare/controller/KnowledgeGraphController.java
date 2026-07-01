package com.cloudcare.controller;

import com.cloudcare.common.Result;
import com.cloudcare.entity.Disease;
import com.cloudcare.entity.Medicine;
import com.cloudcare.entity.Symptom;
import com.cloudcare.service.GCNService;
import com.cloudcare.service.GcnKnowledgeIngestionService;
import com.cloudcare.service.KnowledgeGraphService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/knowledge-graph")
@CrossOrigin(origins = "*")
public class KnowledgeGraphController {

    @Autowired
    private KnowledgeGraphService knowledgeGraphService;

    @Autowired
    private GCNService gcnService;

    @Autowired
    private GcnKnowledgeIngestionService ingestionService;

    private Result<String> mutateGraph(String successMessage, String errorPrefix, Runnable action) {
        try {
            action.run();
            ingestionService.triggerReindexAsync();
            return Result.success(successMessage);
        } catch (Exception e) {
            return Result.error(errorPrefix + ": " + e.getMessage());
        }
    }

    @GetMapping("/disease/{name}")
    public Disease getDiseaseByName(@PathVariable String name) {
        return knowledgeGraphService.findDiseaseByName(name);
    }

    @GetMapping("/diseases/by-symptom/{symptomName}")
    public List<Disease> getDiseasesBySymptom(@PathVariable String symptomName) {
        return knowledgeGraphService.findDiseasesBySymptom(symptomName);
    }

    @GetMapping("/medicine/{name}")
    public Medicine getMedicineByName(@PathVariable String name) {
        return knowledgeGraphService.findMedicineByName(name);
    }

    @GetMapping("/medicines/by-disease/{diseaseName}")
    public List<Medicine> getMedicinesByDisease(@PathVariable String diseaseName) {
        return knowledgeGraphService.findMedicinesByDisease(diseaseName);
    }

    @PostMapping("/medicine")
    public Result<String> addMedicine(@RequestBody Medicine medicine) {
        return mutateGraph("药物添加成功", "添加药物失败", () -> knowledgeGraphService.addMedicine(medicine));
    }

    @PostMapping("/medicine/{medicineName}/disease/{diseaseName}")
    public Result<String> addMedicineToDisease(@PathVariable String medicineName, @PathVariable String diseaseName) {
        return mutateGraph("药物与疾病关系添加成功", "添加药物与疾病关系失败",
                () -> knowledgeGraphService.addMedicineToDisease(medicineName, diseaseName));
    }

    @PostMapping("/disease")
    public Result<String> addDisease(@RequestBody Disease disease) {
        return mutateGraph("疾病添加成功", "添加疾病失败", () -> knowledgeGraphService.addDisease(disease));
    }

    @PostMapping("/symptom")
    public Result<String> addSymptom(@RequestBody Symptom symptom) {
        return mutateGraph("症状添加成功", "添加症状失败", () -> knowledgeGraphService.addSymptom(symptom));
    }

    @PostMapping("/symptom/{symptomName}/disease/{diseaseName}")
    public Result<String> addSymptomToDisease(@PathVariable String symptomName, @PathVariable String diseaseName) {
        return mutateGraph("症状与疾病关系添加成功", "添加症状与疾病关系失败",
                () -> knowledgeGraphService.addSymptomToDisease(symptomName, diseaseName));
    }

    @GetMapping("/full-graph")
    public Result<Map<String, Object>> getFullGraph() {
        try {
            Map<String, Object> graphData = knowledgeGraphService.getFullGraph();
            return Result.success(graphData, "知识图谱数据获取成功");
        } catch (Exception e) {
            return Result.error("获取知识图谱数据失败: " + e.getMessage());
        }
    }

    @DeleteMapping("/medicine/{name}")
    public Result<String> deleteMedicine(@PathVariable String name) {
        return mutateGraph("药物删除成功", "删除药物失败", () -> knowledgeGraphService.deleteMedicine(name));
    }

    @DeleteMapping("/disease/{name}")
    public Result<String> deleteDisease(@PathVariable String name) {
        return mutateGraph("疾病删除成功", "删除疾病失败", () -> knowledgeGraphService.deleteDisease(name));
    }

    @DeleteMapping("/symptom/{name}")
    public Result<String> deleteSymptom(@PathVariable String name) {
        return mutateGraph("症状删除成功", "删除症状失败", () -> knowledgeGraphService.deleteSymptom(name));
    }

    @DeleteMapping("/medicine/{medicineName}/disease/{diseaseName}")
    public Result<String> removeMedicineFromDisease(@PathVariable String medicineName, @PathVariable String diseaseName) {
        return mutateGraph("药物与疾病关系删除成功", "删除药物与疾病关系失败",
                () -> knowledgeGraphService.removeMedicineFromDisease(medicineName, diseaseName));
    }

    @DeleteMapping("/symptom/{symptomName}/disease/{diseaseName}")
    public Result<String> removeSymptomFromDisease(@PathVariable String symptomName, @PathVariable String diseaseName) {
        return mutateGraph("症状与疾病关系删除成功", "删除症状与疾病关系失败",
                () -> knowledgeGraphService.removeSymptomFromDisease(symptomName, diseaseName));
    }

    @PutMapping("/medicine/{name}")
    public Result<String> updateMedicine(@PathVariable String name, @RequestBody Medicine medicine) {
        return mutateGraph("药物更新成功", "更新药物失败",
                () -> knowledgeGraphService.updateMedicine(name, medicine));
    }

    @PutMapping("/disease/{name}")
    public Result<String> updateDisease(@PathVariable String name, @RequestBody Disease disease) {
        return mutateGraph("疾病更新成功", "更新疾病失败",
                () -> knowledgeGraphService.updateDisease(name, disease));
    }

    @PutMapping("/symptom/{name}")
    public Result<String> updateSymptom(@PathVariable String name, @RequestBody Symptom symptom) {
        return mutateGraph("症状更新成功", "更新症状失败",
                () -> knowledgeGraphService.updateSymptom(name, symptom));
    }

    @GetMapping("/diseases")
    public Result<List<Disease>> getAllDiseases() {
        try {
            List<Disease> diseases = knowledgeGraphService.getAllDiseases();
            return Result.success(diseases, "获取所有疾病成功");
        } catch (Exception e) {
            return Result.error("获取疾病列表失败: " + e.getMessage());
        }
    }

    @GetMapping("/medicines")
    public Result<List<Medicine>> getAllMedicines() {
        try {
            List<Medicine> medicines = knowledgeGraphService.getAllMedicines();
            return Result.success(medicines, "获取所有药物成功");
        } catch (Exception e) {
            return Result.error("获取药物列表失败: " + e.getMessage());
        }
    }

    @GetMapping("/symptoms")
    public Result<List<Symptom>> getAllSymptoms() {
        try {
            List<Symptom> symptoms = knowledgeGraphService.getAllSymptoms();
            return Result.success(symptoms, "获取所有症状成功");
        } catch (Exception e) {
            return Result.error("获取症状列表失败: " + e.getMessage());
        }
    }

    @PostMapping("/gcn/propagate")
    public Result<GCNService.PropagationResult> performGCNPropagation(
            @RequestParam(defaultValue = "0.6") double alpha,
            @RequestParam(defaultValue = "3") int iterations) {
        try {
            GCNService.PropagationResult result = gcnService.performPropagation(alpha, iterations);
            return Result.success(result, "GCN特征传播计算成功");
        } catch (Exception e) {
            return Result.error("GCN特征传播计算失败: " + e.getMessage());
        }
    }

    @PostMapping("/gcn/similarity")
    public Result<Double> calculateNodeSimilarity(
            @RequestParam String nodeId1,
            @RequestParam String nodeId2,
            @RequestParam(defaultValue = "0.6") double alpha,
            @RequestParam(defaultValue = "3") int iterations) {
        try {
            GCNService.PropagationResult result = gcnService.performPropagation(alpha, iterations);

            double[] features1 = result.getNodeFeatures().get(nodeId1);
            double[] features2 = result.getNodeFeatures().get(nodeId2);

            if (features1 == null || features2 == null) {
                return Result.error("节点不存在");
            }

            double similarity = gcnService.calculateSimilarity(features1, features2);
            return Result.success(similarity, "节点相似度计算成功");
        } catch (Exception e) {
            return Result.error("节点相似度计算失败: " + e.getMessage());
        }
    }

    @PostMapping("/gcn/recommend-medicines")
    public Result<List<GCNService.MedicineRecommendation>> recommendMedicinesBySymptom(
            @RequestParam Long symptomId,
            @RequestParam(defaultValue = "5") int topK,
            @RequestParam(defaultValue = "0.6") double alpha,
            @RequestParam(defaultValue = "3") int iterations) {
        try {
            List<GCNService.MedicineRecommendation> recommendations =
                    gcnService.recommendMedicinesBySymptom(symptomId, topK, alpha, iterations);
            return Result.success(recommendations, "基于症状的药物推荐成功");
        } catch (Exception e) {
            return Result.error("药物推荐失败: " + e.getMessage());
        }
    }
}
