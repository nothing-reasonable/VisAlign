import { useEffect, useRef } from 'react';
import * as THREE from 'three';

interface PointCloudViewerProps {
  pointsData?: { x: number; y: number; z: number; color: string }[];
  isProcessed?: boolean;
  title?: string;
}

function generateSamplePointCloud() {
  const points = [];
  const count = 5000;
  
  for (let i = 0; i < count; i++) {
    const theta = Math.random() * Math.PI * 2;
    const phi = Math.acos(2 * Math.random() - 1);
    const r = 2 + Math.random() * 0.5;
    
    const x = r * Math.sin(phi) * Math.cos(theta);
    const y = r * Math.sin(phi) * Math.sin(theta);
    const z = r * Math.cos(phi);
    
    // Color based on height
    const hue = (y + 3) / 6;
    const color = `hsl(${180 + hue * 60}, 100%, 50%)`;
    
    points.push({ x, y, z, color });
  }
  
  return points;
}

export function PointCloudViewer({ pointsData, isProcessed, title }: PointCloudViewerProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const sceneRef = useRef<THREE.Scene | null>(null);
  const cameraRef = useRef<THREE.PerspectiveCamera | null>(null);
  const rendererRef = useRef<THREE.WebGLRenderer | null>(null);
  const pointCloudRef = useRef<THREE.Points | null>(null);
  const animationFrameRef = useRef<number | null>(null);
  const mouseRef = useRef({ x: 0, y: 0, isDragging: false, prevX: 0, prevY: 0 });
  const rotationRef = useRef({ x: 0.2, y: 0 });
  const zoomRef = useRef(10);

  useEffect(() => {
    if (!containerRef.current) return;

    // Setup scene
    const scene = new THREE.Scene();
    scene.background = new THREE.Color(0x0a0a0f);
    sceneRef.current = scene;

    // Setup camera
    const camera = new THREE.PerspectiveCamera(
      60,
      containerRef.current.clientWidth / containerRef.current.clientHeight,
      0.1,
      1000
    );
    camera.position.set(5, 3, 5);
    camera.lookAt(0, 0, 0);
    cameraRef.current = camera;

    // Setup renderer
    const renderer = new THREE.WebGLRenderer({ antialias: true });
    renderer.setSize(containerRef.current.clientWidth, containerRef.current.clientHeight);
    renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
    containerRef.current.appendChild(renderer.domElement);
    rendererRef.current = renderer;

    // Add lights
    const ambientLight = new THREE.AmbientLight(0xffffff, 0.4);
    scene.add(ambientLight);

    const pointLight1 = new THREE.PointLight(0xffffff, 1);
    pointLight1.position.set(10, 10, 10);
    scene.add(pointLight1);

    const pointLight2 = new THREE.PointLight(0x00d9ff, 0.5);
    pointLight2.position.set(-10, -10, -10);
    scene.add(pointLight2);

    // Add grid
    const gridHelper = new THREE.GridHelper(10, 20, 0x00d9ff, 0x1a1a2e);
    gridHelper.position.y = -2.5;
    scene.add(gridHelper);

    // Add axes helper
    const axesHelper = new THREE.AxesHelper(3);
    scene.add(axesHelper);

    // Create point cloud
    const points = pointsData || generateSamplePointCloud();
    const geometry = new THREE.BufferGeometry();
    
    const positions = new Float32Array(points.length * 3);
    const colors = new Float32Array(points.length * 3);
    
    points.forEach((point, i) => {
      positions[i * 3] = point.x;
      positions[i * 3 + 1] = point.y;
      positions[i * 3 + 2] = point.z;
      
      const color = new THREE.Color(point.color);
      colors[i * 3] = color.r;
      colors[i * 3 + 1] = color.g;
      colors[i * 3 + 2] = color.b;
    });
    
    geometry.setAttribute('position', new THREE.BufferAttribute(positions, 3));
    geometry.setAttribute('color', new THREE.BufferAttribute(colors, 3));
    
    const material = new THREE.PointsMaterial({
      size: 0.05,
      vertexColors: true,
    });
    
    const pointCloud = new THREE.Points(geometry, material);
    scene.add(pointCloud);
    pointCloudRef.current = pointCloud;

    // Mouse/Touch controls
    const handleMouseDown = (e: MouseEvent | TouchEvent) => {
      mouseRef.current.isDragging = true;
      if (e instanceof MouseEvent) {
        mouseRef.current.prevX = e.clientX;
        mouseRef.current.prevY = e.clientY;
      } else {
        mouseRef.current.prevX = e.touches[0].clientX;
        mouseRef.current.prevY = e.touches[0].clientY;
      }
    };

    const handleMouseMove = (e: MouseEvent | TouchEvent) => {
      if (!mouseRef.current.isDragging) return;

      let clientX, clientY;
      if (e instanceof MouseEvent) {
        clientX = e.clientX;
        clientY = e.clientY;
      } else {
        clientX = e.touches[0].clientX;
        clientY = e.touches[0].clientY;
      }

      const deltaX = clientX - mouseRef.current.prevX;
      const deltaY = clientY - mouseRef.current.prevY;

      rotationRef.current.y += deltaX * 0.01;
      rotationRef.current.x += deltaY * 0.01;
      rotationRef.current.x = Math.max(-Math.PI / 2, Math.min(Math.PI / 2, rotationRef.current.x));

      mouseRef.current.prevX = clientX;
      mouseRef.current.prevY = clientY;
    };

    const handleMouseUp = () => {
      mouseRef.current.isDragging = false;
    };

    const handleWheel = (e: WheelEvent) => {
      e.preventDefault();
      zoomRef.current += e.deltaY * 0.01;
      zoomRef.current = Math.max(3, Math.min(20, zoomRef.current));
    };

    // Add event listeners
    const canvas = renderer.domElement;
    canvas.addEventListener('mousedown', handleMouseDown);
    canvas.addEventListener('mousemove', handleMouseMove);
    canvas.addEventListener('mouseup', handleMouseUp);
    canvas.addEventListener('touchstart', handleMouseDown);
    canvas.addEventListener('touchmove', handleMouseMove);
    canvas.addEventListener('touchend', handleMouseUp);
    canvas.addEventListener('wheel', handleWheel, { passive: false });

    // Animation loop
    const animate = () => {
      if (pointCloudRef.current) {
        pointCloudRef.current.rotation.y += 0.002;
      }

      // Update camera position based on rotation
      if (cameraRef.current) {
        const radius = zoomRef.current;
        cameraRef.current.position.x = radius * Math.cos(rotationRef.current.x) * Math.sin(rotationRef.current.y);
        cameraRef.current.position.y = radius * Math.sin(rotationRef.current.x);
        cameraRef.current.position.z = radius * Math.cos(rotationRef.current.x) * Math.cos(rotationRef.current.y);
        cameraRef.current.lookAt(0, 0, 0);
      }

      if (rendererRef.current && sceneRef.current && cameraRef.current) {
        rendererRef.current.render(sceneRef.current, cameraRef.current);
      }
      
      animationFrameRef.current = requestAnimationFrame(animate);
    };
    animate();

    // Handle resize
    const handleResize = () => {
      if (!containerRef.current || !cameraRef.current || !rendererRef.current) return;
      
      const width = containerRef.current.clientWidth;
      const height = containerRef.current.clientHeight;
      
      cameraRef.current.aspect = width / height;
      cameraRef.current.updateProjectionMatrix();
      rendererRef.current.setSize(width, height);
    };
    window.addEventListener('resize', handleResize);

    // Cleanup
    return () => {
      if (animationFrameRef.current) {
        cancelAnimationFrame(animationFrameRef.current);
      }
      
      canvas.removeEventListener('mousedown', handleMouseDown);
      canvas.removeEventListener('mousemove', handleMouseMove);
      canvas.removeEventListener('mouseup', handleMouseUp);
      canvas.removeEventListener('touchstart', handleMouseDown);
      canvas.removeEventListener('touchmove', handleMouseMove);
      canvas.removeEventListener('touchend', handleMouseUp);
      canvas.removeEventListener('wheel', handleWheel);
      window.removeEventListener('resize', handleResize);
      
      if (rendererRef.current && containerRef.current) {
        containerRef.current.removeChild(rendererRef.current.domElement);
        rendererRef.current.dispose();
      }
      
      if (pointCloudRef.current) {
        pointCloudRef.current.geometry.dispose();
        if (Array.isArray(pointCloudRef.current.material)) {
          pointCloudRef.current.material.forEach(mat => mat.dispose());
        } else {
          pointCloudRef.current.material.dispose();
        }
      }
    };
  }, [pointsData]);

  return (
    <div className="w-full h-full relative">
      <div 
        ref={containerRef} 
        className="w-full h-full bg-zinc-950 rounded-lg overflow-hidden"
        style={{ touchAction: 'none' }}
      />
      {title && (
        <div className="absolute top-3 left-3 px-3 py-1.5 bg-zinc-950/80 backdrop-blur-sm rounded border border-cyan-500/30">
          <p className="text-xs text-cyan-300 font-medium">{title}</p>
        </div>
      )}
      {!isProcessed && (
        <div className="absolute top-3 right-3 px-2 py-1 bg-amber-500/20 backdrop-blur-sm rounded border border-amber-500/50">
          <p className="text-xs text-amber-300 font-medium">Unaligned</p>
        </div>
      )}
      {isProcessed && (
        <div className="absolute top-3 right-3 px-2 py-1 bg-emerald-500/20 backdrop-blur-sm rounded border border-emerald-500/50">
          <p className="text-xs text-emerald-300 font-medium">Aligned</p>
        </div>
      )}
    </div>
  );
}