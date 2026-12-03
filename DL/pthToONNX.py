import torch
import onnxscript
import torch.nn as nn
import torchvision.models as models

class MRBEANVisionModel(nn.Module):
    def __init__(self, num_disaster_classes=6, num_severity_classes=3):
        super(MRBEANVisionModel, self).__init__()
        mobilenet = models.mobilenet_v3_large(weights=None)
        self.features = mobilenet.features
        self.pool = nn.AdaptiveAvgPool2d(1)
        self.flatten = nn.Flatten()

        self.disaster_head = nn.Sequential(
            nn.Linear(960, 256), nn.ReLU(), nn.Dropout(0.3), nn.Linear(256, num_disaster_classes)
        )
        self.severity_head = nn.Sequential(
            nn.Linear(960, 128), nn.ReLU(), nn.Dropout(0.3), nn.Linear(128, num_severity_classes)
        )

    def forward(self, x):
        x = self.features(x)
        x = self.pool(x)
        x = self.flatten(x)
        return self.disaster_head(x), self.severity_head(x)

device = torch.device("cpu")
model = MRBEANVisionModel()
model.load_state_dict(torch.load("best_multitask_vision_model.pth", map_location=device))

model.eval()

dummy_input = torch.randn(1, 3, 224, 224)
onnx_filename = "mrbean_vision.onnx"

print(f"Tracing architecture and exporting to {onnx_filename}:")
torch.onnx.export(
    model,
    dummy_input,
    onnx_filename,
    export_params=True,
    opset_version=17,
    do_constant_folding=True,
    input_names=['input_image'],
    output_names=['disaster_output', 'severity_output']
)

print("\nSuccess! Your model is now framework-independent.")