import { motion } from 'motion/react';
import { Loader2, Cpu } from 'lucide-react';

interface ProcessButtonProps {
  onClick: () => void;
  isProcessing: boolean;
  disabled?: boolean;
}

export function ProcessButton({ onClick, isProcessing, disabled }: ProcessButtonProps) {
  return (
    <motion.button
      initial={{ opacity: 0, y: 10 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.3, delay: 0.1 }}
      onClick={onClick}
      disabled={disabled || isProcessing}
      className={`
        relative w-full py-4 rounded-xl font-semibold
        transition-all duration-300
        ${disabled || isProcessing
          ? 'opacity-50 cursor-not-allowed'
          : 'hover:scale-[1.02] active:scale-[0.98] cursor-pointer'
        }
      `}
    >
      {/* Gradient Background */}
      <div className="absolute inset-0 rounded-xl bg-gradient-to-r from-cyan-600 via-blue-600 to-cyan-600 opacity-100" />
      
      {/* Glow Effect */}
      <div className="absolute inset-0 rounded-xl blur-lg bg-gradient-to-r from-cyan-500 via-blue-500 to-cyan-500 opacity-60 animate-pulse" />
      
      {/* Border Glow */}
      <div className="absolute inset-[-2px] rounded-xl bg-gradient-to-r from-cyan-400 via-blue-400 to-cyan-400 opacity-30 blur-sm" />
      
      {/* Content */}
      <div className="relative flex items-center justify-center space-x-2 text-white">
        {isProcessing ? (
          <>
            <Loader2 className="w-5 h-5 animate-spin" />
            <span>Processing...</span>
          </>
        ) : (
          <>
            <Cpu className="w-5 h-5" />
            <span>Process Point Cloud</span>
          </>
        )}
      </div>
      
      {/* Animated shine effect */}
      {!isProcessing && !disabled && (
        <motion.div
          className="absolute inset-0 rounded-xl"
          animate={{
            background: [
              'linear-gradient(90deg, transparent 0%, rgba(255,255,255,0) 50%, transparent 100%)',
              'linear-gradient(90deg, transparent 0%, rgba(255,255,255,0.1) 50%, transparent 100%)',
              'linear-gradient(90deg, transparent 0%, rgba(255,255,255,0) 50%, transparent 100%)',
            ],
          }}
          transition={{
            duration: 2,
            repeat: Infinity,
            ease: 'linear',
          }}
        />
      )}
    </motion.button>
  );
}
