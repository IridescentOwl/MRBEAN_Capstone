import numpy as np
import tensorflow as tf
from PIL import Image

model_path = r"mrbean_tf_model\mrbean_vision_float32.tflite"
print(f"Loading {model_path}...")

interpreter = tf.lite.Interpreter(model_path=model_path)
interpreter.allocate_tensors()

input_details = interpreter.get_input_details()[0]
output_details = interpreter.get_output_details()

disaster_labels = {0: 'Earthquake', 1: 'Fire', 2: 'Flood', 3: 'Hurricane', 4: 'Landslide', 5: 'Not a Disaster'}
severity_labels = {0: 'Little or None', 1: 'Mild', 2: 'Severe'}

def preprocess_image(image_path, expected_shape):
    img = Image.open(image_path).convert('RGB')

    img = img.resize((224, 224))

    img_array = np.array(img, dtype=np.float32) / 255.0

    mean = np.array([0.485, 0.456, 0.406], dtype=np.float32)
    std = np.array([0.229, 0.224, 0.225], dtype=np.float32)
    img_array = (img_array - mean) / std

    if expected_shape[1] == 3:
        img_array = np.transpose(img_array, (2, 0, 1))

    return np.expand_dims(img_array, axis=0)

test_image_path = "download.jpg"

input_shape = input_details['shape']
input_data = preprocess_image(test_image_path, input_shape)

interpreter.set_tensor(input_details['index'], input_data)
interpreter.invoke()

out_0 = interpreter.get_tensor(output_details[0]['index'])[0]
out_1 = interpreter.get_tensor(output_details[1]['index'])[0]

if len(out_0) == 6:
    pred_disaster = np.argmax(out_0)
    pred_severity = np.argmax(out_1)
else:
    pred_severity = np.argmax(out_0)
    pred_disaster = np.argmax(out_1)

print("\n--- MRBEAN FLOAT16 OFFLINE ANALYSIS ---")
print(f"Disaster Type: {disaster_labels[pred_disaster]}")
print(f"Damage Severity: {severity_labels[pred_severity]}")